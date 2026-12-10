# 中继部署

需要 Node.js 22 或以上。所有队友连接同一中继和房间。不要将个人 token 作为公用房间口令。

## 创建房间

```sh
npm ci
node provision.mjs squad play.example.org 玩家UUID 玩家ID
```

该命令创建或更新本目录 `rooms.json`，为指定玩家生成随机 token，并在 `invites/玩家UUID.json` 输出该玩家的客户端配置。每位队友执行一次；重新为已有 UUID 生成会轮换该玩家 token。将邀请文件交给对应玩家即可。邀请中的 relay 默认是本机，公网使用时改成实际 `wss://` 地址。

UUID 必须使用实际服务器给玩家的 UUID：离线服与正版服可能不同。游戏服务器地址必须与客户端 `/bl status` 显示的一致，包括显式端口及别名。

`rooms.json` 示例（示例 token 不可用于正式部署）：

```json
{
  "squad": {
    "server": "play.example.org",
    "members": [
      {"uuid":"00000000-0000-4000-8000-000000000001", "name":"Alice", "token":"replace-with-a-unique-random-token-at-least-32-chars"}
    ]
  }
}
```

启动：

```sh
npm start
```

默认监听 `127.0.0.1:8765`，供反向代理使用。环境变量：`HOST`、`PORT`、`BATTLELINK_ROOMS`（默认 `rooms.json`）。健康检查 `GET /health`。配置在启动时加载，改成员后需重启。

## 公网 TLS

可使用 Caddy，配置例如：

```caddyfile
battle.example.org {
    reverse_proxy 127.0.0.1:8765
}
```

DNS 指向中继所在主机，开放 443，客户端使用 `wss://battle.example.org`。游戏服务器地址仅用于房间绑定，不是中继地址；两者可以部署在不同主机。

生产环境让进程管理器维护 `node server.mjs`，工作目录指向本目录。凭证文件设置为仅管理员和服务账号可读。不要将 `rooms.json`、`invites` 放入公开版本库。

## 协议与资源

- 第一条消息 `hello`：协议号 1、服务器、房间、UUID、玩家名称、个人 token。每个 token 绑定成员身份，同身份不能重复在线。
- 连接 5 秒内必须认证。每连接每秒最多 12 条消息，观察更新间隔至少 400ms。
- 输入帧最多 64KiB，压缩输入解压后同样限 64KiB。
- 观察、标点、取消、响应、击杀报告分别为 `observe/ping/cancel/ack/kill`。
- 广播为 `state`，响应私信为 `notice`。支持客户端 hello 声明 `compression: gzip`，快照使用 gzip 二进制帧，客户端大观察包同样压缩。
- 同房间同维度每轮快照仅聚合 / 压缩一次。慢连接缓冲超过 512KiB 断开；每 15 秒 ping 检查。
- 250 成员 / 房间，250 目标 / 观察者，1000 目标 / 聚合快照；最多 1000 个 WebSocket 连接。
- 房间按维度隔离观察与标点，击杀榜为房间会话范围。
- 标点默认 30 秒，每人仅一个，每个响应者只延时一次 15 秒，最多存在 120 秒。
- 网络成员默认友方，个体客户端可再手动覆盖。相互矛盾的非成员阵营报告以最近观察为准，同时间敌方优先。

这套认证约束“谁能加入战术房间”，不是 Mojang 账号认证，也不是游戏服务器权威状态验证。成员 token 泄露可被冒用，可信房间成员仍可能提交错误目标或击杀。不要将其用于权威战绩排名。

运行 `npm test` 测试生命周期、隔离、认证和压缩协议。`npm run loadtest` 在本机启动临时中继与 250 个客户端，15 秒后自动退出；可用 `CLIENTS`、`SECONDS` 调整。压测进程同时模拟客户端，CPU / 内存指标包括模拟器本身。
