# zhituo

单模块 Spring Boot 2.7.2 后端，Java 8、Maven、MySQL。

## 本机启动

运行接口调用监控时，直接使用下方[本机接口监控环境启动](#本机接口监控环境启动)步骤。项目编译目标为 Java 8，当前监控 JDBC 驱动在 Java 8 运行时会报 `URLDecoder.decode` 方法缺失。

```bash
export JAVA_HOME=/Users/natasha/data/code/api-config/.local-run/jdk8/zulu8.98.0.107-ca-jdk8.0.512-macosx_aarch64/Contents/Home
export PATH="$JAVA_HOME/bin:$PATH"
mvn -Dmaven.repo.local=.tool-cache/m2 spring-boot:run
```

默认端口 8080。数据库连接使用 MYSQL_HOST、MYSQL_PORT、MYSQL_DATABASE、MYSQL_USER、MYSQL_PASSWORD 环境变量，默认数据库名 zhituo。数据库尚未自动创建，不执行任何业务建表或写入。

### 本机接口监控环境启动

接口调用监控依赖本机 Lima 虚拟机中的 ClickHouse。下次电脑重启或虚拟机停机后，按以下顺序启动。ClickHouse 数据目录已经保存在 `~/.lima/zhituo-clickhouse`，不需要重新初始化或执行建表脚本。

```bash
# 1. 启动原有 ClickHouse 虚拟机
LIMA=/private/tmp/zhituo-clickhouse-22.3/lima-runtime/bin/limactl
$LIMA list zhituo-clickhouse
# 仅当状态为 Stopped 时执行，Running 时跳过
$LIMA start --tty=false zhituo-clickhouse

# 2. 虚拟机启动后启动 ClickHouse（只在 8123 尚未监听时执行）
$LIMA shell zhituo-clickhouse -- sudo sh -c \
  'cd /opt/zhituo-clickhouse && ROSETTA_DISABLE_AOT=1 ./clickhouse server --config-file=/opt/zhituo-clickhouse/config.xml --daemon --errorlog=/run/zhituo-ch-error.log'

# 3. 验证 ClickHouse
$LIMA shell zhituo-clickhouse -- sudo sh -c \
  'curl -fsS "http://127.0.0.1:8123/?query=SELECT%201"'
# 宿主机也应返回 1，确认 Lima 已转发 8123
curl -fsS "http://127.0.0.1:8123/?query=SELECT%201"

# 4. 确认本机 MySQL 已启动，使用已验证的 JDK 17 启动后端
cd /Users/natasha/data/code/zhituo
export JAVA_HOME=$(/usr/libexec/java_home -v 17)
export PATH="$JAVA_HOME/bin:$PATH"
export CLICKHOUSE_CLUSTER=local_monitor
export EXPERT_SERVICE_BASE_URL=http://127.0.0.1:18082
export CLICKHOUSE_JDBC_URL='jdbc:clickhouse://127.0.0.1:8123/LQ13_DataGovernance'
mvn -Dmaven.repo.local=.tool-cache/m2 spring-boot:run -Dspring-boot.run.arguments=--server.address=127.0.0.1

# 5. 另一个终端启动前端
cd /Users/natasha/data/code/智拓报表前端/RmReport
VITE_API_PROXY_TARGET=http://127.0.0.1:8080 npm run dev -- --host 127.0.0.1 --port 5173 --strictPort
```

打开 `http://127.0.0.1:5173/interface-monitor`。另开终端检查端口并用历史样例验证前端代理和数据库。确认返回业务码 `200`，样例保留时可查到 1 条耗时 12000 毫秒的成功链路。

```bash
lsof -nP -iTCP:3306 -iTCP:8123 -iTCP:8080 -iTCP:5173 -sTCP:LISTEN
curl -fsS -H 'Content-Type: application/json' \
  -d '{"startTime":"2026-12-15 16:54:00.000","endTime":"2026-12-15 16:56:00.000"}' \
  http://127.0.0.1:5173/zhituo/api/v1/interface-monitor/chain-statistics
```

Lima 工具放在临时目录，系统清理后如找不到 `limactl`，先恢复 Lima 2.2.1 到原位置或将 `LIMA` 指向本机同版本程序，并确保挂载源 `/tmp/zhituo-clickhouse-22.3` 存在。虚拟机内程序和配置在 `/opt/zhituo-clickhouse`，数据在 `/var/lib/zhituo-clickhouse`。遇到 Rosetta 映射错误时检查第 2 步的 `ROSETTA_DISABLE_AOT=1`。

如果第 1 步提示 `guest agent binary could not be found`，先从虚拟机启动镜像恢复一次 guest agent，再重复第 1 步。

```bash
mkdir -p /private/tmp/zhituo-clickhouse-22.3/lima-runtime/share/lima
bsdtar -xOf ~/.lima/zhituo-clickhouse/cidata.iso lima-guestagent \
  > /private/tmp/zhituo-clickhouse-22.3/lima-runtime/share/lima/lima-guestagent.Linux-aarch64
```

组件知识与模型上下文已迁至 [component-knowledge](../component-knowledge/README.md)，独立服务默认 8081，使用原有知识表。

报表提供检索选项、顶部统计、分支行规划覆盖及规划明细接口，参数与响应见 [接口说明](docs/report-api.md)。未匹配路由通过统一异常处理器返回错误响应。

## 验证

```bash
bash scripts/java-quality.sh verify src/main/java/
bash scripts/backend-gate.sh src/main/java/
```

hook 依赖项目自身的 Git 仓库，启用方式见 scripts/HOOKS.md；需用户审查信任。

首次启动前按[监控部署说明](docs/skill-runtime-incremental-design.md)建表、迁移和刷新。接口调用监控见 [接口说明](docs/interface-monitor-api.md)。从配置服务迁移数据库时，使用 [合库说明](database/merge-api-config.md)。
