package test;

import client.HttpClient;
import client.HttpResponse;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class PostTest {
    private static final String HOST = "localhost";
    private static final int PORT = 8080;

    public static void main(String[] args) throws Exception {
        System.out.println("=== POST功能测试 ===\n");
        if (!waitForServer()) {
            System.out.println("错误: 服务器未启动！");
            return;
        }
        System.out.println("服务器连接成功\n");
        testSimplePost();
        testFormPost();
        testApiPost();

        System.out.println("\n=== 测试完成 ===");
    }

    private static boolean waitForServer() {
        System.out.print("等待服务器启动");
        for (int i = 0; i < 10; i++) {
            try (Socket s = new Socket(HOST, PORT)) {
                System.out.println(" ✓");
                return true;
            } catch (IOException e) {
                System.out.print(".");
                try {
                    Thread.sleep(500);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                }
            }
        }
        System.out.println(" ✗");
        return false;
    }

    /**
     * 发送HTTP请求
     */
    private static Response sendRequest(String method, String path,
                                        Map<String, String> headers,
                                        byte[] bodyBytes) throws IOException {
        try (Socket socket = new Socket(HOST, PORT)) {
            socket.setSoTimeout(5000);
            OutputStream out = socket.getOutputStream();
            InputStream in = socket.getInputStream();

            // 构建请求
            StringBuilder request = new StringBuilder();
            request.append(method).append(" ").append(path).append(" HTTP/1.1\r\n");
            request.append("Host: ").append(HOST).append("\r\n");

            if (headers != null) {
                for (Map.Entry<String, String> entry : headers.entrySet()) {
                    request.append(entry.getKey()).append(": ").append(entry.getValue()).append("\r\n");
                }
            }

            if (bodyBytes != null && bodyBytes.length > 0) {
                request.append("Content-Length: ").append(bodyBytes.length).append("\r\n");
            }

            request.append("Connection: close\r\n\r\n");

            // 发送请求
            out.write(request.toString().getBytes(StandardCharsets.UTF_8));
            if (bodyBytes != null && bodyBytes.length > 0) {
                out.write(bodyBytes);
            }
            out.flush();

            // 读取响应
            return readResponse(in);
        }
    }

    /**
     * 读取响应
     */
    private static Response readResponse(InputStream in) throws IOException {
        BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));

        // 状态行
        String statusLine = reader.readLine();
        if (statusLine == null) {
            return new Response("", -1, "", new HashMap<>(), new byte[0]);
        }

        // 解析状态码
        int statusCode = -1;
        String statusMessage = "";
        String[] parts = statusLine.split(" ", 3);
        if (parts.length >= 2) {
            try {
                statusCode = Integer.parseInt(parts[1]);
            } catch (NumberFormatException e) {
                statusCode = -1;
            }
            if (parts.length >= 3) {
                statusMessage = parts[2];
            }
        }

        // 读取头部
        Map<String, String> headers = new HashMap<>();
        String line;
        while ((line = reader.readLine()) != null && !line.isEmpty()) {
            int colonIndex = line.indexOf(':');
            if (colonIndex > 0) {
                String key = line.substring(0, colonIndex).trim().toLowerCase();
                String value = line.substring(colonIndex + 1).trim();
                headers.put(key, value);
            }
        }

        // 读取响应体
        byte[] body = new byte[0];
        if (headers.containsKey("content-length")) {
            try {
                int length = Integer.parseInt(headers.get("content-length"));
                if (length > 0) {
                    body = readBytes(in, length);
                }
            } catch (NumberFormatException e) {
                // 忽略
            }
        }

        return new Response(statusLine, statusCode, statusMessage, headers, body);
    }

    private static byte[] readBytes(InputStream in, int length) throws IOException {
        byte[] buffer = new byte[length];
        int totalRead = 0;
        while (totalRead < length) {
            int read = in.read(buffer, totalRead, length - totalRead);
            if (read == -1) break;
            totalRead += read;
        }
        return buffer;
    }

    // ========== 测试用例 ==========

    private static void testSimplePost() {
        System.out.println("1. 测试简单POST请求:");

        try {
            String formData = "name=test&value=123";
            byte[] bodyBytes = formData.getBytes(StandardCharsets.UTF_8);

            Map<String, String> headers = new HashMap<>();
            headers.put("Content-Type", "application/x-www-form-urlencoded");

            Response response = sendRequest("POST", "/submit", headers, bodyBytes);

            if (response.statusCode == 200) {
                System.out.println("  ✓ 成功 (200)");
                String body = response.getBodyAsString();
                if (body.contains("test") || body.contains("123")) {
                    System.out.println("  ✓ 响应包含提交的数据");
                }
            } else if (response.statusCode == 404) {
                System.out.println("  ✗ 404 - 端点未实现");
            } else {
                System.out.println("  ✗ 失败 (" + response.statusCode + ")");
            }
        } catch (Exception e) {
            System.out.println("  ✗ 异常: " + e.getMessage());
        }
    }

    private static void testFormPost() {
        System.out.println("\n2. 测试表单数据:");

        HttpClient client = new HttpClient();

        String[][] testCases = {
                {"普通数据", "username=test&password=123"},
                {"中文数据", "name=张三&city=北京"},
                {"空值测试", "field1=&field2=value&field3="},
                {"URL保留字符", "query=a+b%20c&param=foo%26bar"},
                {"标点符号", "text=Hello,world!?;:'\"[]{}"},
                {"空格处理", "first=John&last=Doe%20Smith&middle=van%20der"},
                {"连续空格", "text=multiple%20%20%20spaces"},
                {"各种空白符", "tab=%09&newline=%0A&cr=%0D"},
                {"单参数", "single=value"},
                {"多参数", "a=1&b=2&c=3&d=4&e=5"},
                {"大量参数", generateManyParams(50)},
                {"form-urlencoded", "name=value", "application/x-www-form-urlencoded"},
                {"json数据", "{\"name\":\"张三\",\"age\":30}", "application/json"}
        };

        int passed = 0;
        for (String[] testCase : testCases) {
            String name = testCase[0];
            String data = testCase[1];

            System.out.print("  测试" + name + "... ");

            try {
                // 解析表单数据为Map
                Map<String, String> formData = new HashMap<>();
                String[] pairs = data.split("&");
                for (String pair : pairs) {
                    String[] keyValue = pair.split("=", 2);
                    if (keyValue.length >= 1) {
                        String key = keyValue[0];
                        String value = keyValue.length == 2 ? keyValue[1] : "";
                        formData.put(key, value);
                    }
                }

                // 使用HttpClient的postForm方法
                HttpResponse response = client.postForm("http://localhost:8080/submit", formData);

                if (response.getStatusCode() == 200) {
                    System.out.println("✓");
                    passed++;
                } else {
                    System.out.println("✗ (" + response.getStatusCode() + ")");
                }
            } catch (Exception e) {
                System.out.println("✗ (异常)");
                e.printStackTrace();
            }
        }

        System.out.println("  通过: " + passed + "/" + testCases.length);
    }

    private static void testApiPost() {
        System.out.println("\n3. 测试API接口:");

        // 有效登录测试
        System.out.print("  有效登录... ");
        try {
            String data = "username=admin&password=123456";
            byte[] bodyBytes = data.getBytes(StandardCharsets.UTF_8);
            Map<String, String> headers = new HashMap<>();
            headers.put("Content-Type", "application/x-www-form-urlencoded");

            Response response = sendRequest("POST", "/api/login", headers, bodyBytes);

            if (response.statusCode == 200) {
                System.out.println("✓ (200)");
            } else if (response.statusCode == 404) {
                System.out.println("✗ (404)");
            } else {
                System.out.println("✗ (" + response.statusCode + ")");
            }
        } catch (Exception e) {
            System.out.println("✗ (异常)");
        }

        // 无效登录测试
        System.out.print("  无效登录... ");
        try {
            String data = "username=wrong&password=wrong";
            byte[] bodyBytes = data.getBytes(StandardCharsets.UTF_8);
            Map<String, String> headers = new HashMap<>();
            headers.put("Content-Type", "application/x-www-form-urlencoded");

            Response response = sendRequest("POST", "/api/login", headers, bodyBytes);

            if (response.statusCode == 200) {
                System.out.println("✓ (200)");
            } else if (response.statusCode == 401 || response.statusCode == 403) {
                System.out.println("✓ (" + response.statusCode + ")");
            } else if (response.statusCode == 404) {
                System.out.println("✗ (404)");
            } else {
                System.out.println("✗ (" + response.statusCode + ")");
            }
        } catch (Exception e) {
            System.out.println("✗ (异常)");
        }
    }

    // ========== 响应类 ==========

    private static class Response {
        final String statusLine;
        final int statusCode;
        final String statusMessage;
        final Map<String, String> headers;
        final byte[] body;

        Response(String statusLine, int statusCode, String statusMessage,
                 Map<String, String> headers, byte[] body) {
            this.statusLine = statusLine;
            this.statusCode = statusCode;
            this.statusMessage = statusMessage;
            this.headers = headers;
            this.body = body;
        }

        String getBodyAsString() {
            return new String(body, StandardCharsets.UTF_8);
        }
    }
    private static String generateManyParams(int count) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < count; i++) {
            if (i > 0) sb.append("&");
            sb.append("param").append(i).append("=value").append(i);
        }
        return sb.toString();
    }
}