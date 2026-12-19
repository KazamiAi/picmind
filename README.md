# PicMind

支持多图发布、AI 图片解读和内容审核的图片社区。

- **创作**　批量上传、图片裁剪、草稿续编、AI 解读预览和图组发布。
- **浏览**　按关键字、时间、方向与内容偏好筛选，查看作者主页、图片详情和实时更新。
- **互动**　邮箱注册与登录、点赞、评论、关注及互相关注后的私信。
- **审核**　异步生成标签与解释，处理内容分级、复核和反馈。支持智谱、通义千问以及兼容 OpenAI 的多模态接口。

技术栈包括 Vue 3、TypeScript、Pinia、Element Plus、Spring Boot、MyBatis-Plus、MySQL、Redis 和 Flyway。

## 本地运行

准备 JDK 21、Maven 3.9、Node.js 22.12+ 和带 Compose 的 Docker。

1. 复制 `backend/.env.example` 为 `backend/.env`，给 `DB_PASSWORD` 填入自己生成的随机口令。建议用至少 32 位随机字母和数字。配置采用每行 `KEY=value`，无需引号。后端和 Compose 共用这一文件，请勿提交。
2. 在仓库根目录启动 MySQL、Redis 和本地测试邮箱，等待数据库就绪后启动后端。

```sh
docker compose --env-file backend/.env --profile dev-mail up -d --wait
cd backend
mvn spring-boot:run
```

3. 在仓库根目录另开终端运行前端。

```sh
cd frontend
npm ci
npm run dev
```

打开 [PicMind](http://localhost:5173)。开发服务器将 `/api` 转发到后端的 `8080` 端口。注册支持数字 QQ 邮箱或 Gmail 格式。使用示例配置时，验证码在 [Mailpit 本地收件箱](http://localhost:8025) 查看，不会发送到真实邮箱。

## 配置

- **存储**　Compose 将 MySQL 和 Redis 分别映射至本机 `13306`、`16379`。使用已有服务时先建立 `utf8mb4` 的空库，修改数据库和 Redis 连接配置。后端以 `backend` 为工作目录启动，Flyway 自动执行迁移，上传文件默认写入 `backend/data/uploads`。
- **AI 服务**　将 `AI_PRIMARY` 设为 `openai`、`zhipu` 或 `qwen`。使用 OpenAI 兼容服务时填写 `OPENAI_BASE_URL`、`OPENAI_MODEL` 和 `OPENAI_API_KEY`，基础地址后会追加 `/chat/completions`。其他两种服务分别设置 `ZHIPU_API_KEY` 或 `QWEN_API_KEY`。可按需要配置 `ZHIPU_MODEL`、`QWEN_MODEL`。模型需要支持图片输入。
- **数据流向**　AI 解读和发布审核会向配置的服务发送缩略图及相关提示。示例关闭备用服务。没有有效服务时可以启动应用，但 AI 预览和发布审核无法完成。
- **管理权限**　不预置管理账号。由数据库管理员核对已注册的用户，再按用户 ID 将其 `sys_user.role` 设置为 `ADMIN`。
- **停止依赖**　在仓库根目录运行 `docker compose --env-file backend/.env --profile dev-mail down`，保留数据库和 Redis 卷。
