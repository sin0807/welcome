#!/usr/bin/env bash
# ============================================================
# 面试 Demo 验收脚本（生产/本地通用）
# 用法:
#   BASE_URL=http://<公网IP> bash scripts/verify-api.sh
# 依赖: curl（无需 jq，token 用 sed 提取）
# 验收点:
#   1) 普通账号访问资源 B → 必须 401/403
#   2) 测试账号(vip_demo)访问资源 B → 必须 200
#   3) 核心链路回归（注册/重复名/违规名/密码错误/资源A/健康检查）
# 全部 PASS 才代表部署验收通过。
# ============================================================
set -u

BASE_URL="${BASE_URL:-http://localhost:8080}"
VIP_USER="${VIP_USER:-vip_demo}"
VIP_PASS="${VIP_PASS:-Vip@123456}"
PASS=0
FAIL=0

say() { printf '%s\n' "$*"; }
ok()  { PASS=$((PASS + 1)); printf '  ✓ %s\n' "$*"; }
bad() { FAIL=$((FAIL + 1)); printf '  ✗ %s\n' "$*"; }

expect_status() { # $1=label  $2=期望  $3=实际
  if [ "$3" = "$2" ]; then ok "$1 (HTTP $2)"; else bad "$1（期望 $2，实际 $3）"; fi
}

http_code() { # $1=method $2=path [$3=token] [$4=json]
  local auth=""
  [ -n "${3:-}" ] && auth="Authorization: Bearer $3"
  if [ -n "${4:-}" ]; then
    curl -s -o /dev/null -w '%{http_code}' -X "$1" "$BASE_URL$2" \
      -H 'Content-Type: application/json' -H "$auth" -d "$4"
  else
    curl -s -o /dev/null -w '%{http_code}' -X "$1" "$BASE_URL$2" -H "$auth"
  fi
}

get_token() { # $1=username $2=password
  curl -s -X POST "$BASE_URL/api/auth/login" -H 'Content-Type: application/json' \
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
say "== 1) 普通账号访问资源 B → 必须 401/403 =="
code=$(http_code GET /api/resource-b)
if [ "$code" = "401" ] || [ "$code" = "403" ]; then
  ok "匿名访问资源 B（HTTP $code）"
else
  bad "匿名访问资源 B（期望 401/403，实际 $code）"
fi

register_body=$(curl -s -X POST "$BASE_URL/api/auth/register" -H 'Content-Type: application/json' \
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
say "== 3) 核心链路回归 =="
code=$(http_code GET /api/resource-a "$token")
expect_status "普通账号访问资源 A" 200 "$code"

code=$(http_code POST /api/auth/register "" "{\"username\":\"$username\",\"password\":\"$password\"}")
expect_status "重复注册名" 409 "$code"

code=$(http_code POST /api/auth/register "" '{"username":"大傻逼","password":"pass1234"}')
expect_status "违规注册名(mock)" 400 "$code"

code=$(http_code POST /api/auth/login "" "{\"username\":\"$username\",\"password\":\"wrong-pass\"}")
expect_status "密码错误登录" 401 "$code"

say ""
printf '结果: PASS=%d  FAIL=%d\n' "$PASS" "$FAIL"
[ "$FAIL" -eq 0 ]
