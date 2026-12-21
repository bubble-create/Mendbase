/*
package com.repairsystem;

import com.google.zxing.*;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.ZipInputStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.mysql.MySQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties={"repair.bootstrap.phone=13800000000", "repair.bootstrap.password=test-password",
                    "repair.report-url=https://report.example/repair"})
class RepairApiTest {


    @DynamicPropertySource
    static void services(DynamicPropertyRegistry config) {
        if (System.getenv("REPAIR_TEST_DB_URL") != null) {
            config.add("spring.datasource.url", () -> System.getenv("REPAIR_TEST_DB_URL"));
            config.add("spring.datasource.username", () -> System.getenv("REPAIR_TEST_DB_USER"));
            config.add("spring.datasource.password", () -> System.getenv("REPAIR_TEST_DB_PASSWORD"));
            config.add("spring.data.redis.host", () -> System.getenv("REPAIR_TEST_REDIS_HOST"));
            config.add("spring.data.redis.port", () -> System.getenv("REPAIR_TEST_REDIS_PORT"));
            config.add("spring.data.redis.password", () -> System.getenv("REPAIR_TEST_REDIS_PASSWORD"));
            return;
        }

        var mysql = new MySQLContainer("mysql:8.4.13");
        mysql.withCopyFileToContainer(org.testcontainers.utility.MountableFile.forHostPath(
                java.nio.file.Path.of("MySQL/script.sql").toAbsolutePath()), "/docker-entrypoint-initdb.d/01-business.sql");
        var cache = new GenericContainer<>("redis:7.4-alpine").withExposedPorts(6379);
        mysql.start();
        cache.start();
        config.add("spring.datasource.url", mysql::getJdbcUrl);
        config.add("spring.datasource.username", mysql::getUsername);
        config.add("spring.datasource.password", mysql::getPassword);
        config.add("spring.data.redis.host", cache::getHost);
        config.add("spring.data.redis.port", () -> cache.getMappedPort(6379));
        config.add("spring.data.redis.password", () -> "");
    }

    @LocalServerPort int port;
    @Autowired ObjectMapper json;
    @Autowired StringRedisTemplate redis;
    @Autowired JdbcTemplate jdbc;
    @Autowired SimpUserRegistry subscribers;
    @Autowired WebApplicationContext context;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    private HttpRequest.Builder request(String path, String token) {
        var req = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).timeout(Duration.ofSeconds(15));
        if (token != null) req.header("Authorization", "Bearer " + token);
        return req;
    }

    private JsonNode call(String method, String path, Object body, String token, int status) throws Exception {
        var req = request(path, token).header("Content-Type", "application/json")
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() :
                        HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build();
        var response = http.send(req, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as("%s %s: %s", method, path, response.body()).isEqualTo(status);
        return response.body().isBlank() ? null : json.readTree(response.body());
    }

    private String login(String phone) throws Exception {
        return call("POST", "/api/auth/login", Map.of("phone", phone, "password", "test-password"), null, 200)
                .get("accessToken").asString();
    }

    private long room(String token) throws Exception {
        long building = call("POST", "/api/buildings", Map.of("name", "楼-" + UUID.randomUUID()), token, 201)
                .get("buildingId").asLong();
        return call("POST", "/api/rooms", Map.of("buildingId", building, "name", "机房 A", "computerTotal", 3),
                token, 201).get("roomId").asLong();
    }

    private String newAdmin(String token) throws Exception {
        String phone = "1" + ThreadLocalRandom.current().nextLong(1_000_000_000L, 10_000_000_000L);
        var account = call("POST", "/api/admins", Map.of("role","ADMIN","phone",phone,"name","维修员",
                "email","tech@example.test","password","test-password"), token, 201);
        assertThat(account.has("adminPassword")).isFalse();
        assertThat(jdbc.queryForObject("SELECT admin_password FROM administrator WHERE admin_phone = ?",
                String.class, phone)).startsWith("$2");
        return login(phone);
    }

    @Test
    void accountAdministrationRequiresSuperAdmin() throws Exception {
        var mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        mvc.perform(delete("/api/admins/1").with(user("2").roles("ADMIN"))).andExpect(status().isForbidden());
    }

    @Test
    void bearerPermissionsRevocationAndExpiry() throws Exception {
        call("GET", "/api/admins", null, null, 401);
        call("GET", "/api/orders", null, "bad-token", 401);
        call("POST", "/api/auth/login", Map.of("phone","13800000000","password","wrong"), null, 401);
        var root = login("13800000000");
        var tech = newAdmin(root);
        call("GET", "/api/admins", null, tech, 403);
        call("GET", "/api/orders", null, tech, 200);
        call("POST", "/api/auth/logout", null, tech, 204);
        call("GET", "/api/orders", null, tech, 401);
        String key = "repair:token:" + root;
        assertThat(redis.getExpire(key)).isBetween(1L, 28800L);
        redis.expire(key, Duration.ofMillis(100));
        await().atMost(Duration.ofSeconds(5)).until(() -> !redis.hasKey(key));
        call("GET", "/api/orders", null, root, 401);
    }

    @Test
    void workflowNotificationAndHistory() throws Exception {
        String root = login("13800000000");
        String tech = newAdmin(root);
        long room = room(root);
        String keyword = "显示器-" + UUID.randomUUID();
        var report = Map.of("roomId", room, "computerNumber", 2, "problem", keyword, "userName", "同学", "userPhone", "13800000001", "userEmail", "user@example.test");
        var frames = new StompFrames();
        var socket = http.newWebSocketBuilder().buildAsync(URI.create("ws://127.0.0.1:" + port + "/ws"), frames).join();
        long order;
        try {
            socket.sendText("CONNECT\naccept-version:1.2\nhost:localhost\nAuthorization:Bearer " + root + "\n\n\0", true).join();
            assertThat(frames.next()).startsWith("CONNECTED");
            String subscription = UUID.randomUUID().toString();
            socket.sendText("SUBSCRIBE\nid:" + subscription + "\ndestination:/topic/receiveOrder\n\n\0", true).join();
            await().atMost(Duration.ofSeconds(5)).until(() ->
                    !subscribers.findSubscriptions(s -> s.getId().equals(subscription)).isEmpty());
            order = call("POST", "/api/orders", report, null, 201).get("orderId").asLong();
            assertThat(frames.next()).startsWith("MESSAGE").endsWith("\n\n" + order + "\0");
        } finally {
            socket.abort();
        }
        assertThat(call("POST", "/api/orders", report, null, 409).get("detail").asString())
                .contains("已有未完成的工单");
        assertThat(call("GET", "/api/rooms/" + room, null, root, 200).get("computerEnable").asInt()).isEqualTo(2);
        String path = "/api/orders/" + order;
        call("POST", path + "/complete", Map.of("remark","完成"), tech, 409);
        call("POST", path + "/accept", null, tech, 204);
        call("POST", path + "/accept", null, root, 409);
        call("POST", path + "/complete", Map.of("remark","完成"), root, 403);
        call("POST", path + "/complete", Map.of("remark","已修复"), tech, 204);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM orders WHERE order_id=?", Integer.class, order)).isZero();
        assertThat(jdbc.queryForObject("SELECT remark FROM complete_order WHERE order_id=?", String.class, order)).isEqualTo("已修复");
        assertThat(jdbc.queryForObject("SELECT computer_disable FROM class WHERE class_id=?", Integer.class, room)).isZero();
        String filter = "&keyword=" + java.net.URLEncoder.encode(keyword, StandardCharsets.UTF_8);
        var history = call("GET", "/api/orders?history=true&size=1" + filter, null, tech, 200);
        assertThat(history.get("total").asInt()).isEqualTo(1);
        assertThat(history.get("items").get(0).get("roomName").asString()).isEqualTo("机房 A");
        assertThat(call("GET", "/api/orders?page=1" + filter, null, tech, 200).get("total").asInt()).isZero();
        assertThat(call("GET", "/api/rooms/" + room, null, root, 200).get("computerEnable").asInt()).isEqualTo(3);
        call("POST", "/api/orders", report, null, 201);
    }

    static class StompFrames implements WebSocket.Listener {
        private final BlockingQueue<String> frames = new LinkedBlockingQueue<>();
        private final StringBuilder buffer = new StringBuilder();
        @Override
        public CompletionStage<?> onText(WebSocket socket, CharSequence data, boolean last) {
            buffer.append(data);
            if (last) {
                frames.add(buffer.toString());
                buffer.setLength(0);
            }
            socket.request(1);
            return null;
        }
        String next() throws InterruptedException { return frames.poll(8, TimeUnit.SECONDS); }
    }

    @Test
    void simultaneousReportsAndClaimsHaveOneWinner() throws Exception {
        String first = login("13800000000");
        String second = newAdmin(first);
        long room = room(first);
        String report = json.writeValueAsString(Map.of("roomId", room, "computerNumber", 1,
                "problem", "键盘", "userName", "报修人", "userPhone", "13800000001", "userEmail", "user@example.test"));
        var submit = request("/api/orders", null).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(report)).build();
        var left = http.sendAsync(submit, HttpResponse.BodyHandlers.ofString());
        var right = http.sendAsync(submit, HttpResponse.BodyHandlers.ofString());
        assertThat(List.of(left.join().statusCode(), right.join().statusCode())).containsExactlyInAnyOrder(201, 409);
        var created = left.join().statusCode() == 201 ? left.join() : right.join();
        long id = json.readTree(created.body()).get("orderId").asLong();
        String accept = "/api/orders/" + id + "/accept";
        var claim1 = http.sendAsync(request(accept, first).POST(HttpRequest.BodyPublishers.noBody()).build(),
                HttpResponse.BodyHandlers.ofString());
        var claim2 = http.sendAsync(request(accept, second).POST(HttpRequest.BodyPublishers.noBody()).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(List.of(claim1.join().statusCode(), claim2.join().statusCode())).containsExactlyInAnyOrder(204, 409);
        assertThat(call("GET", "/api/rooms/" + room, null, first, 200).get("computerDisable").asInt()).isOne();
    }

    @Test
    void attachmentsQrCodesPaginationAndApiDescription() throws Exception {
        String root = login("13800000000");
        long room = room(root);
        String unique = UUID.randomUUID().toString();
        byte[] png;
        try (var bytes = new ByteArrayOutputStream()) {
            ImageIO.write(new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB), "PNG", bytes);
            png = bytes.toByteArray();
        }
        String boundary = "test-boundary";
        var multipart = HttpRequest.BodyPublishers.concat(
                HttpRequest.BodyPublishers.ofString("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"photo.png\"\r\nContent-Type: image/png\r\n\r\n"),
                HttpRequest.BodyPublishers.ofByteArray(png), HttpRequest.BodyPublishers.ofString("\r\n--" + boundary + "--\r\n"));
        var upload = http.send(request("/api/attachments", null)
                .header("Content-Type","multipart/form-data; boundary=" + boundary).POST(multipart).build(), HttpResponse.BodyHandlers.ofString());
        assertThat(upload.statusCode()).as(upload.body()).isEqualTo(201);
        String id = json.readTree(upload.body()).get("id").asString();
        for (int n=1; n<=2; n++) {
            var report = new HashMap<String,Object>(Map.of("roomId",room,"computerNumber",n,"userName","同学","userPhone","13800000001","userEmail","user@example.test","problem",unique));
            if (n == 1) report.put("attachmentId", id);
            call("POST", "/api/orders", report, null, 201);
        }
        var page = call("GET", "/api/orders?size=1&page=2&keyword=" + unique, null, root, 200);
        assertThat(page.get("total").asInt()).isEqualTo(2);
        assertThat(page.get("items").size()).isOne();
        assertThat(page.get("items").get(0).get("attachmentId").asString()).isEqualTo(id);
        var download = http.send(request("/api/attachments/" + id, root).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
        assertThat(download.body()).isEqualTo(png);
        var zip = http.send(request("/api/rooms/" + room + "/qrcodes?start=1&end=2", root).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
        assertThat(zip.statusCode()).isEqualTo(200);
        long building = call("GET", "/api/rooms/" + room, null, root, 200).get("buildingId").asLong();
        try (var entries = new ZipInputStream(new ByteArrayInputStream(zip.body()))) {
            for (int n=1; n<=2; n++) {
                assertThat(entries.getNextEntry().getName()).isEqualTo("computer-" + n + ".png");
                var image = ImageIO.read(new ByteArrayInputStream(entries.readAllBytes()));
                var bitmap = new BinaryBitmap(new HybridBinarizer(new BufferedImageLuminanceSource(image)));
                assertThat(new MultiFormatReader().decode(bitmap).getText())
                        .isEqualTo("https://report.example/repair?buildingId=" + building + "&roomId=" + room + "&computerNumber=" + n);
            }
            assertThat(entries.getNextEntry()).isNull();
        }
        var docs = call("GET","/v3/api-docs",null,null,200);
        assertThat(docs.at("/components/securitySchemes/bearer/scheme").asString()).isEqualTo("bearer");
        assertThat(docs.get("paths").get("/api/orders").has("post")).isTrue();
        assertThat(docs.get("paths").get("/api/orders").get("post").has("security")).isFalse();
        assertThat(docs.get("paths").get("/api/orders").get("get").get("security").get(0).has("bearer")).isTrue();
        assertThat(call("GET","/actuator/health",null,null,200).get("status").asString()).isEqualTo("UP");
    }
}
*/
