# 面试 Demo：注册/登录 + 资源 A/B 强制鉴权 + LLM 用户名审核

一个前后端同源的完整 Demo：Vue 3 前端打进 Spring Boot 单 jar，部署在 Render 免费实例。

## 怎么登录

- 打开部署地址（如 `https://xxxx.onrender.com/`），点"去注册"或用测试账号登录。
- **测试账号（VIP）**：`vip_demo` / `Vip@123456` —— 能访问资源 B。
- **新注册账号（USER）**：注册后自动登录，默认只能访问资源 A，访问资源 B 会被后端返回 403。

> 首次访问如果等了 30 秒左右才有响应，属于免费实例的正常唤醒时间（已用定时任务
> 保持热启动，但偶发休眠仍可能发生），不代表服务异常；刷新一次即可。

## 怎么触发 LLM 违规判断看效果

注册页输入违规用户名后提交，会依次看到「检测中 → 疑似违规 + 原因」：

- 已接真实 LLM（`MODERATION_PROVIDER=openai`）：输入 `你是傻B`、`sb123`、`cnm` 等变体
- 未接 Key 的 mock 模式：输入 `大傻逼`、`裸聊加微信`（命中内置词库）

LLM 服务异常时（超时/限流/报错），注册不会瘫痪：按降级策略放行并标记「待人工复核」。

## 资源 B 入口在哪

- 网页：登录后 Dashboard 的「资源 B」卡片，普通账号会看到友好的 403 说明。
- 直连接口（面试官常用方式）：`GET /api/resource-b`，带 `Authorization: Bearer <token>`，
  普通账号返回 403、VIP 账号返回 200——权限由后端强制校验，前端只是展示层。

## 本地运行

```bash
# 后端（默认 mock provider，无需 Key）
cd backend
mvn spring-boot:run

# 前端开发模式（热更新，proxy 到 8080）
cd frontend
npm install
npm run dev
```

生产合包：`powershell -ExecutionPolicy Bypass -File scripts\build-bundle.ps1`
然后 `cd backend && mvn -DskipTests package`。

## 文档

- 部署手册：[deploy/DEPLOY.md](deploy/DEPLOY.md)
- Prompt 调试心得：[docs/PROMPT_LOG.md](docs/PROMPT_LOG.md)
- 最终说明文档（5 个规定标题）：[docs/INTERVIEW_REPORT.md](docs/INTERVIEW_REPORT.md)
- 验收脚本：`bash scripts/verify-api.sh`（降级专项见 DEPLOY.md §7）；
  Postman 版：[scripts/demo.postman_collection.json](scripts/demo.postman_collection.json)
