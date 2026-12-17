# 校园自习室预约管理系统

本地需要 Docker Compose v2、Bash 和 OpenSSL。Windows 可用 Git Bash。

1. 首次部署时，启动脚本从 `deploy/admin.bcrypt` 读取课程演示用的管理员密码哈希。如需自定义初始密码，可在启动前导出 `RMS_ADMIN_PASSWORD_HASH`，其值应为单行 BCrypt 哈希。环境变量优先。
2. 从仓库根目录运行 `bash deploy/start-local.sh` 构建并启动。要直接复用本机已有镜像，运行 `bash deploy/start-local.sh --no-build --pull never`。首次运行会生成本地数据库密码与自签名证书。
3. 脚本等待后端健康检查通过后执行 `deploy/init-admin.sql` 创建 `admin`。已有管理员保留原密码和状态，同名普通用户会触发报错。缺少有效哈希时，补齐后重新运行脚本即可。单独执行 `docker compose up` 不会执行此初始化步骤。

打开 https://localhost:8443 查看页面，使用 /api/v1/health 检查连接。用 `docker compose down` 停止，数据库保存在命名卷。

学生可在浏览器中注册、预约、签到签退和申诉。管理员可维护场地、核验签到、复核违约并导出统计。首次启动后在仓库根目录用 Bash 运行以下命令装载本地演示账号和场地。请等待健康接口返回 UP。

```sh
docker compose exec -T db sh -c 'MYSQL_PWD="$MYSQL_PASSWORD" exec mysql -u"$MYSQL_USER" "$MYSQL_DATABASE"' < deploy/demo/seed.sql
```

开发账号和两座统计样本见 [演示数据](deploy/demo/README.md)。接口、入参、角色和返回字段见 [OpenAPI](contracts/openapi.json)。[详细设计](docs/实验三_校园自习室预约管理系统详细设计说明_第四组.docx) 包含业务流程与验收边界。

## 后端接口和运行说明

接口使用 `/api/v1` 前缀。时间戳需带时区。服务端按上海时间计算业务日期。

- 查询房间时可同时传 `startAt` 和 `endAt`。返回的 `openingHours` 是当天开放时段，`openForSlot` 表示开放规则能否覆盖整个查询区间。房间容量按座位总数计算。查座时可重复传 `attributes`，例如 `attributes=靠窗&attributes=电源` 要求两项同时匹配。
- 管理员更新座位时省略 `attributes` 会保留原标签，传空数组则清空。开放规则支持原来的单条对象，也支持对象数组。每个星期几从指定生效日开始整体替换，同一天可有多个不重叠时段，未提交的星期几保持原样。变更影响有效预约时，HTTP 409 的 `data.affectedReservations` 列出冲突，整批变更回滚。
- 发码时仅传 `code` 会立即生效，也可同时传 `validFrom` 和 `validUntil` 指定五分钟窗口。签到码按六位数字字符串传递。预约记录会返回签到、签退时刻和签到方式。
- 自动发码通过管理员的「现场签到 → 选择自习室 → 打开门口签到屏」使用。显示页可提前打开，房间有已开始且尚未截止的待签到预约时自动发码，有效期五分钟。只要仍有预约可签到，保持页面开启即可换码。同一房间统一使用当前码，已安排的手动码仍按原规则使用。
- `GET /me` 中的 `canReserve` 表示当前学生的信用资格，提交预约时会再次校验。学生在 `GET /violations/{id}/events` 查看本人处理历史，管理员使用 `GET /admin/violations/{id}/events`。复核支持原有的 `CONFIRM`、`SUPPLEMENT` 和 `REVOKE`，也接受设计文档中的 `KEEP` 和 `RETURN_FOR_INFO`。
- `GET /admin/audit-logs` 支持按对象类型、编号或操作人筛选，每页 50 条。`GET /admin/overview` 返回今天开始的未取消预约数、其中已签到的学生人数、待复核数、各房间使用率和含今天在内的近七天热门时段。当前使用率按正在使用的座位数除以当前开放且非维护的座位数计算。无开放座位时返回 `null`。

### 数据库备份和恢复

Compose 的 `backup` 服务每小时检查一次，在每天首次检查时生成 MySQL 一致性快照，按上海日期保留最近 14 天。文件存放在独立的 `backups` 命名卷。使用 `docker compose logs backup` 查看结果。备份包含账号哈希和业务数据，须限制访问。删除数据卷会同时失去本机备份，请另行保存需要长期留存的副本。

默认保留全部审计记录。需要按 180 天清理时，在本地 `.env` 配置 `RMS_PRUNE_AUDIT=true` 并重新创建备份服务。仅在成功写出新的当日备份后清理超过 180 天的审计日志，不删除预约和违约事件。

在独立的空测试库恢复时，先从 `docker compose exec backup ls /backups` 选择快照，使用 Git Bash 执行以下命令。将日期换为实际快照日期，`RMS_TEST_DB_CONTAINER` 需指向已配置同名空数据库的测试容器。

```sh
export MSYS_NO_PATHCONV=1
docker compose exec -T backup gzip -dc /backups/reservation-YYYY-MM-DD.sql.gz |
  docker exec -i "$RMS_TEST_DB_CONTAINER" sh -c 'MYSQL_PWD="$MYSQL_PASSWORD" exec mysql -u"$MYSQL_USER" "$MYSQL_DATABASE"'
```

## 并行开发

三个独立 checkout 从架构 PR 合入 dev 的同一 SHA 创建。Zexuan114514/Reservation-Management-System 为推送远端，每个模块独立向 cmbtzz/Reservation-Management-System 的 dev 开 PR。身份模块拥有用户与审计，场地预约拥有开放规则与预约状态，履约运营拥有签到、违约、信用和统计。模块通过 backend 内的 contract 接口协作。跨模块写操作共用调用者事务，锁定顺序为用户、座位、预约，批量座位按主键升序锁定。

## 开发规则与验收假设

|规则|实现与验证|
|---|---|
|预约范围（开发默认）|允许今天至第七天，最长四小时，同一学生或座位的有效区间不得重叠，采用左闭右开区间。|
|履约（设计规则）|开始后十五分钟截止，后台每分钟扫描，第二十分钟检查释放结果；禁止截止后人工签到。仅距离开始严格超过三十分钟方可取消。|
|提前签退与场地冲突（开发默认）|即时释放剩余时段，实际签退时刻终止占用计时；场地变更与有效预约冲突返回 409 和受影响预约。|
|信用（开发默认）|仅计已确认且未撤销事件，按发生时刻排序，每次有效事件回看三十天；达到三次时触发七天暂停，后续满足条件的事件重新起算。撤销后重算，补充材料不单独改变既有裁决。|
|统计（开发默认）|分子分母按上海时区与查询窗口求交，座位开放规则与可用历史决定分母。签到率按截止已到且未取消的预约统计，归属预约开始日；零分母返回 null。两座样例应得到 0.625 与 0.5。|

C2 合入前按两座样本、跨日边界与第四次违约样本复核这些默认值。AC-01 至 AC-07 分别覆盖按时段查座、并发排重、超时释放、人工签到、撤销重算、移动端流程和统计复算。发布评审另记录查询、预约和签到的 P95，以及并发条件下的成功与冲突数量。

## 集成验收

可复现步骤及本轮实测数据见 [验收记录](tests/acceptance/README.md)。
