FROM eclipse-temurin:21-jre
WORKDIR /app
COPY target/*.jar app.jar
# Le connecteur détient les identifiants Odoo et PrintFlow : il ne tourne pas en root (il n'écrit rien sur disque).
RUN useradd --system --no-create-home --shell /usr/sbin/nologin connector
USER connector
EXPOSE 8094
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=70", "-jar", "app.jar"]
