# 生产镜像（backend-guide §17）：只装 JRE，jar 在宿主用 mvnw 打好后拷进来。
# 构建前置：cd demo && .\mvnw.cmd -B -DskipTests package
FROM eclipse-temurin:21-jre

WORKDIR /app

# 时区与中文/数学题面输出
ENV TZ=Asia/Shanghai \
    LANG=C.UTF-8 \
    JAVA_TOOL_OPTIONS="-Xmx512m -XX:MaxMetaspaceSize=192m -XX:ActiveProcessorCount=2 -XX:+ExitOnOutOfMemoryError"

COPY target/glean.jar /app/glean.jar

# 上传目录：compose 里挂成命名卷，容器重建不丢图
RUN mkdir -p /data/upload
VOLUME ["/data/upload"]

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "/app/glean.jar", "--spring.profiles.active=compose"]
