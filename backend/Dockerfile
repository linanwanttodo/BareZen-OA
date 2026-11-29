# ============================================
# BareZen_OA 后端 Docker 多阶段构建
# ============================================
# 构建阶段
FROM eclipse-temurin:21-jdk-alpine AS builder

WORKDIR /app

# 先复制构建配置文件，利用 Docker 缓存加速
COPY build.gradle.kts settings.gradle.kts gradlew ./
COPY gradle gradle
RUN chmod +x gradlew

# 下载依赖（仅当 build.gradle.kts 变化时才会重新执行）
RUN ./gradlew dependencies --no-daemon --quiet 2>/dev/null || true

# 复制源码并构建
COPY bz_framework_core bz_framework_core
COPY bz_web_app bz_web_app
RUN ./gradlew :bz_web_app:bootJar --no-daemon

# ============================================
# 运行阶段 - 最小化镜像
FROM eclipse-temurin:21-jre-alpine

# 安全：使用非 root 用户运行
RUN addgroup -S appgroup && adduser -S appuser -G appgroup

# 运行期依赖：
# curl    健康检查
# mariadb-client  提供 mysqldump（DbBackupServiceImpl 依赖外部命令）
# tzdata  使 TZ=Asia/Shanghai 生效（alpine 基础镜像默认无时区库）
RUN apk add --no-cache curl mariadb-client tzdata

WORKDIR /app

# 只复制构建产物（Fat Jar），不需要 libs/
COPY --from=builder /app/bz_web_app/build/libs/*.jar app.jar

# 上传/日志/备份目录必须预先存在且归 appuser 所有。
# 若目录不存在，Docker 挂载命名卷时会以 root:root 创建空目录，appuser 无法写入，
# 表现为上传失败、文件日志缺失。此处一次性创建并授权。
RUN mkdir -p /app/uploads /app/logs /app/backup \
    && chown -R appuser:appgroup /app

EXPOSE 8080

ENV TZ=Asia/Shanghai
ENV SPRING_PROFILES_ACTIVE=prod
ENV SERVER_PORT=8080

# 健康检查使用 shell 形式，便于读取 SERVER_PORT
HEALTHCHECK --interval=30s --timeout=5s --start-period=40s --retries=3 \
    CMD curl -sf "http://localhost:${SERVER_PORT}/api/common/v1/health" || exit 1

# 使用非 root 用户
USER appuser

# JVM：按容器内存上限比例分配堆（配合 compose 的 mem_limit），避免固定 -Xmx 与容器限制不一致
ENTRYPOINT ["java", \
    "-jar", \
    "-XX:InitialRAMPercentage=25", \
    "-XX:MaxRAMPercentage=70", \
    "-XX:+UseG1GC", \
    "-XX:MaxGCPauseMillis=200", \
    "-XX:+ExitOnOutOfMemoryError", \
    "/app/app.jar"]
