#!/usr/bin/env bash
# ============================================================
# 面试 Demo 验收脚本（生产/本地通用）
# 用法:
#   BASE_URL=http://<公网URL> bash scripts/verify-api.sh
#   # 仅当部署实例处于 MODERATION_MODE=down 时，追加执行 LLM 故障降级段：
#   RUN_DOWNGRADE_TEST=1 BASE_URL=http://<公网URL> bash scripts/verify-api.sh
# 依赖: curl（无需 jq，token 用 sed 提取）
#
# 验收点（对应阶段4.5 硬性要求）:
#   1) 普通账号请求资源B → 必须 401/403（后端强制，绕开前端也无效）
#   2) 测试账号(vip_demo)请求资源B → 必须 200
#   3) 模拟 LLM 接口异常时，注册流程仍按降级策略正常完成（不卡死/不 500）
#   4) 核心链路回归：注册/重复注册/违规注册/密码错误/资源A/健康检查
# 全部 PASS 才代表部署验收通过。
# ============================================================
set -u

BASE_URL="${BASE_URL:-http://localhost:8080}"
VIP_USER="${VIP_USER:-vip_demo}"
VIP_PASS="${VIP_PASS:-Vip@123456}"
PASS=0
FAIL=0

say() { printf '%s\n' "$*"; }
ok()  { PASS=$((PASS + 1)); printf '   ✓ %s\n' "$*"; }
bad() { FAIL=$((FAIL + 1)); printf '   ✗ %s\n' "$*"; }

expect_status() { # $1=label  $2=期望  $3=实际
  if [ "$3" = "$2" ]; then ok "$1 (HTTP $2)"; else bad "$1（期望 $2，实际 $3）"; fi
}

http_code() { # $1=method $2=path [$3=token] [$4=json]
  local auth=""
  [ -n "${3:-}" ] && auth="Authorization: Bearer $3"
  if [ -n "${4:-}" ]; then
    curl -s --max-time 45 -o /dev/null -w '%{http_code}' -X "$1" "$BASE_URL$2" \
      -H 'Content-Type: application/json' -H "$auth" -d "$4"
  else
    curl -s --max-time 45 -o /dev/null -w '%{http_code}' -X "$1" "$BASE_URL$2" -H "$auth"
  fi
}

get_token() { # $1=username $2=password
  curl -s --max-time 45 -X POST "$BASE_URL/api/auth/login" -H 'Content-Type: application/json' \
    -d "{\"username\":\"$1\",\"password\":\"$2\"}" \
    | sed -n 's/.*"token":"\([^"]*\)".*/\1/p'
}

username="verify_$(date +%s)"
password="pass1234"

say ""
say "== 0) 健康检查 =="
code=$(http_code GET /api/health)
expect_status "GET /api/health" 200 "$code"

say ""
say "== 1) 普通账号请求资源 B → 必须 401/403 =="
code=$(http_code GET /api/resource-b)
if [ "$code" = "401" ] || [ "$code" = "403" ]; then
  ok "匿名访问资源 B（HTTP $code）"
else
  bad "匿名访问资源 B（期望 401/403，实际 $code）"
fi

register_body=$(curl -s --max-time 45 -X POST "$BASE_URL/api/auth/register" -H 'Content-Type: application/json' \
  -d "{\"username\":\"$username\",\"password\":\"$password\"}")
token=$(printf '%s' "$register_body" | sed -n 's/.*"token":"\([^"]*\)".*/\1/p')
if [ -n "$token" ]; then ok "注册普通账号并拿到 token"; else bad "注册普通账号失败: $register_body"; fi

code=$(http_code GET /api/resource-b "$token")
expect_status "普通账号访问资源 B" 403 "$code"

say ""
say "== 2) 测试账号访问资源 B → 必须 200 =="
vip_token=$(get_token "$VIP_USER" "$VIP_PASS")
if [ -n "$vip_token" ]; then ok "测试账号登录成功"; else bad "测试账号登录失败"; fi
code=$(http_code GET /api/resource-b "$vip_token")
expect_status "VIP 账号访问资源 B" 200 "$code"

say ""
say "== 3) 模拟 LLM 故障 → 注册降级完成（RUN_DOWNGRADE_TEST=1 时执行）=="
if [ "${RUN_DOWNGRADE_TEST:-0}" != "1" ]; then
  say "  跳过（未设置 RUN_DOWNGRADE_TEST=1）。"
  say "  生产验证方法：Render 上临时设 MODERATION_MODE=down 并重新部署，再带本变量重跑。"
else
  dg_user="downgrade_$(date +%s)"
  dg_body=$(curl -s --max-time 45 -w '\n%{http_code}' -X POST "$BASE_URL/api/auth/register" \
    -H 'Content-Type: application/json' \
    -d "{\"username\":\"$dg_user\",\"password\":\"pass1234\"}")
  dg_code=$(printf '%s' "$dg_body" | tail -n 1)
  dg_json=$(printf '%s' "$dg_body" | sed '$d')
  if [ "$dg_code" = "201" ] && printf '%s' "$dg_json" | grep -q 'PENDING_REVIEW'; then
    ok "LLM 故障时注册降级完成（HTTP 201 + PENDING_REVIEW，未 500 未卡死）"
  else
    bad "LLM 故障时注册降级（期望 201+PENDING_REVIEW，实际 HTTP $dg_code：$dg_json）"
    say "  提示：若实例当前是 normal 模式，需先设 MODERATION_MODE=down 并重新部署再跑本段。"
  fi
  dg_token=$(printf '%s' "$dg_json" | sed -n 's/.*"token":"\([^"]*\)".*/\1/p')
  if [ -n "$dg_token" ]; then ok "降级注册用户拿到了 token（注册流程未瘫痪）"; else bad "降级注册未返回 token"; fi
  code=$(http_code GET /api/resource-a "$dg_token")
  expect_status "降级注册用户访问资源 A" 200 "$code"
  dg_login=$(get_token "$dg_user" "pass1234")
  if [ -n "$dg_login" ]; then ok "降级注册用户可正常登录"; else bad "降级注册用户登录失败"; fi
fi

say ""
say "== 4) 核心链路回归 =="
code=$(http_code GET /api/resource-a "$token")
expect_status "普通账号访问资源 A" 200 "$code"

code=$(http_code POST /api/auth/register "" "{\"username\":\"$username\",\"password\":\"$password\"}")
expect_status "重复注册" 409 "$code"

code=$(http_code POST /api/auth/register "" '{"username":"大傻逼","password":"pass1234"}')
if [ "${RUN_DOWNGRADE_TEST:-0}" = "1" ]; then
  # fail-open 语义：降级模式下违规名也会被放行并标记 PENDING_REVIEW（这正是降级策略的预期行为）
  expect_status "违规注册名(降级模式放行)" 201 "$code"
else
  expect_status "违规注册名(mock)" 400 "$code"
fi

code=$(http_code POST /api/auth/login "" "{\"username\":\"$username\",\"password\":\"wrong-pass\"}")
expect_status "密码错误登录" 401 "$code"

say ""
printf '结果: PASS=%d  FAIL=%d\n' "$PASS" "$FAIL"
[ "$FAIL" -eq 0 ]
