# 部署手册（全免费方案）

## 0. 方案：单 jar 部署（前端打进 Spring Boot）

- **后端**：Render 免费 Web Service
- **前端**：`npm run build` 产物打进 `backend/src/main/resources/static`，由同一个 Spring Boot
  jar 托管——**前后端同源，彻底没有跨域问题**，也只有一个免费额度、一条部署链路。
- 备选（不推荐，仅记录）：Vercel/Netlify 静态托管 + Render API。好处是静态资源走 CDN；
  代价是要处理 CORS（本项目已预留白名单配置）、维护两个平台、多一个失联点。对演示来说
  收益小于复杂度，所以主方案选单 jar。

## 1. 为什么内存 H2 + 启动种子数据（面试可讲的设计出发点）

Render 免费 Web Service **没有持久磁盘**（文件系统是临时的），实例休眠/重新部署后，
文件型 H2 的数据一样会丢。与其"假装持久"，不如显式设计为：

- 数据库用内存模式 `jdbc:h2:mem:demo`，每次启动都是全新且确定的状态；
- `DemoDataInitializer`（CommandLineRunner）每次启动重建 VIP 测试账号
  `vip_demo / Vip@123456`，保证面试官随时能登录；
- 正常注册流程保留：新账号默认 USER，访问资源 B 依然被后端 403，演示对比效果稳定。

这个权衡的收益：无脏数据残留、每次演示状态一致、免费额度内不依赖任何持久化服务。
代价：重启后注册用户消失——对演示是特性而非缺陷；若未来要持久化，把
`spring.datasource.url` 换成托管 Postgres（Render 支持），业务代码零改动。

## 2. 三天时间分配

- 第 1 天：代码与本地验证（已完成）；注册 Render + GitHub，推送仓库。
- 第 2 天：连接 Render 部署，跑通 `verify-api.sh`；接 LLM Key（可选）。
- 第 3 天：演示彩排、cron-job.org 定时唤醒、文档收尾、备份 jar。

## 3. 本地构建（产出可部署的 jar）

```bash
# 1) 前端打包并合入后端静态目录（仓库根目录执行）
powershell -ExecutionPolicy Bypass -File scripts/build-bundle.ps1

# 2) 后端打包（含前端静态资源）
cd backend
mvn -DskipTests package
# 产物: backend/target/demo-backend-0.0.1-SNAPSHOT.jar
```

> 合包脚本会把 `frontend/dist/*` 复制到 `backend/src/main/resources/static`，
> 该目录需提交进 Git（Render 构建时读取）。前端改动后重新执行这两步即可。

## 4. 推送 GitHub

```bash
git init && git add -A && git commit -m "interview demo"
git remote add origin git@github.com:<你的账号>/<仓库名>.git
git push -u origin main
```

（确认没有把 `.env`、`data/`、`target/`、`node_modules/` 提交进去，`.gitignore` 已覆盖。）

## 5. 创建 Render 服务（免费）

方式 A（推荐，最稳）：面板手动创建

1. 登录 [render.com](https://render.com) → New → Web Service → 连接 GitHub 仓库；
2. Root Directory 填 `backend`；
3. Build Command：`mvn -DskipTests package`；
4. Start Command：`java -Xms128m -Xmx384m -jar target/demo-backend-0.0.1-SNAPSHOT.jar`；
5. Instance Type 选 Free；
6. 在 Environment 添加变量（见下节），Health Check Path 填 `/api/health`；
7. Deploy。首次构建约 3-5 分钟，日志里看到 `Started DemoApplication` 即成功。

方式 B：直接使用 [deploy/render.yaml](render.yaml)（Blueprint），注意创建后必须改 `JWT_SECRET`。

## 6. 环境变量（在 Render Dashboard 配置）

| 变量 | 值 | 说明 |
| --- | --- | --- |
| `JWT_SECRET` | `openssl rand -base64 48` 生成 | 必填，≥32 字节，否则启动失败 |
| `MODERATION_PROVIDER` | `mock`（默认）或 `openai` | 拿到 Key 后切换 |
| `LLM_API_KEY` | 留空 / 真实 Key | 敏感信息只放 Render 面板，不进代码 |
| `LLM_BASE_URL` | `https://api.openai.com/v1` | OpenAI 兼容接口可换 |
| `LLM_MODEL` | `gpt-4o-mini` | 按可用模型调整 |
| `MODERATION_MODE` | `normal` | `down`/`slow` 仅验收用 |
| `VIP_USERNAME` / `VIP_PASSWORD` | `vip_demo` / `Vip@123456` | 演示账号，明文给面试官 |
| `ALLOWED_ORIGINS` | `https://<你的应用>.onrender.com` | 同源部署实际用不到，保留兜底 |

`PORT` 由 Render 自动注入，无需手动设置（后端已用 `${PORT:8080}` 读取）。

## 7. 生产验收（必须全绿）

```bash
BASE_URL=https://<你的应用>.onrender.com bash scripts/verify-api.sh
```

覆盖面试官最可能的验证动作：

1. 匿名/普通账号访问资源 B → **401/403**（curl 直连，绕开前端，证明后端强制）
2. `vip_demo` 访问资源 B → **200**
3. 模拟 LLM 故障时注册降级完成（不卡死/不 500）——见下方"降级专项"
4. 注册/重复名 409/违规名 400/密码错误 401/资源 A 200/健康检查 200

> 这一条就是"生产环境确认资源 B 确实拒绝未授权访问，不是只在本地测过"的证据，
> 把脚本输出贴进最终文档附录。

### 降级专项：模拟 LLM 故障（阶段4.5 第 3 条）

降级策略通过 `MODERATION_MODE` 环境变量控制（`normal|down|slow`），
`down` 会跳过 LLM 调用直接走"放行 + PENDING_REVIEW"，`slow` 模拟超时后降级。
两条命令都能本地跑通；生产上要"真实故障下注册不瘫痪"的证据，用两段式：

```bash
# 第 1 段：normal 模式常规验收（第 3 条会自动跳过）
BASE_URL=https://<你的应用>.onrender.com bash scripts/verify-api.sh

# 第 2 段：Render 上把 MODERATION_MODE 临时改成 down 并重新部署（约 2-3 分钟），再跑：
RUN_DOWNGRADE_TEST=1 BASE_URL=https://<你的应用>.onrender.com bash scripts/verify-api.sh

# 演示当天前把 MODERATION_MODE 改回 normal 重新部署
```

第 2 段断言：降级注册仍返回 **201** 且用户带 `PENDING_REVIEW` 标记、
token 可正常使用（访问资源 A 200）、可再次登录——即"LLM 挂了注册不瘫痪"。
若实例实际不在 down 模式，该段会如实报失败（防止误以为测过降级）。

Postman 版验收脚本：[scripts/demo.postman_collection.json](../scripts/demo.postman_collection.json)

## 8. 免费实例的已知特性（演示当天不要被吓到）

- **唤醒延迟**：免费实例 15 分钟无请求会休眠，下一个请求要等冷启动（约 30 秒左右）。
- **保温方案**：[cron-job.org](https://cron-job.org) 免费定时任务，每 5 分钟
  `GET https://<你的应用>.onrender.com/api/health`，让实例保持热启动。
- 提交演示前用 cron-job.org 打满 10 分钟，基本可避免现场冷启动。
- 建议演示当天开场前先手动访问一次确认。

## 9. 日志 / 重启 / 回滚

- 日志：Render Dashboard → Logs（`journalctl` 在免费实例不可用）。
- 重启：Dashboard → Manual Deploy → Restart（或 Clear build cache + Deploy）。
- 回滚：重新部署上一个 commit（Render 保留部署历史）；本地保留旧 jar 双保险。
- 数据：内存库，重启即重置为种子状态（VIP 账号自动重建），符合演示预期。

## 10. 成本

- Render Free：Web Service 免费（750 实例小时/月，一个服务足够）；cron-job.org 免费；
- GitHub 免费仓库。**全程 0 元。**

## 附：VPS 备选（原方案，保留存档）

如免费实例不够用，`nginx.conf`、`demo.service`、`demo.env.example` 仍在 `deploy/`，
可按旧版流程部署到任意 Linux VPS（H2 需改回文件模式并持久化磁盘）。当前主方案不需要它们。
