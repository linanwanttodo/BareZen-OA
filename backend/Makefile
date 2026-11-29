.PHONY: env-up env-down dev-api clean

# 启动数据库和 Redis 环境
env-up:
	docker-compose up -d

# 停止并移除环境
env-down:
	docker-compose down

# 启动后端开发服务 (bz_web_app)
# 默认 profile 为 prod，本地开发必须显式指定 dev
dev-api:
	SPRING_PROFILES_ACTIVE=dev ./gradlew :bz_web_app:bootRun

# 清理构建产物
clean:
	./gradlew clean
