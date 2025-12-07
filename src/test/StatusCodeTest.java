package test;

import client.HttpClient;
import client.HttpResponse;
import java.util.*;
import java.net.*;
import java.io.*;

public class StatusCodeTest {
    private HttpClient client;

    public StatusCodeTest() {
        this.client = new HttpClient();
    }

    public void runTests() {
        System.out.println("HTTP状态码功能测试\n");

        Map<String, TestCase> tests = new LinkedHashMap<>();

        // 必需的状态码测试
        tests.put("200", new TestCase("/", 200, "正常页面"));
        tests.put("301", new TestCase("/redirect", 301, "永久重定向"));
        tests.put("302", new TestCase("/temp-redirect", 302, "临时重定向"));
        tests.put("404", new TestCase("/not-found-12345.html", 404, "文件不存在"));
        tests.put("500", new TestCase("/error", 500, "服务器错误"));

        // 测试405（需要直接发送PUT请求）
        TestCase test405 = new TestCase("/", 405, "不支持的方法");
        test405.method = "PUT";
        tests.put("405", test405);

        int passed = 0;
        int total = tests.size();

        for (Map.Entry<String, TestCase> entry : tests.entrySet()) {
            String code = entry.getKey();
            TestCase testCase = entry.getValue();

            System.out.print("测试 " + testCase.description + " (" + code + ") ... ");

            int status;
            if ("PUT".equals(testCase.method)) {
                status = sendPutRequest(testCase.path);
            } else {
                HttpResponse response = client.get("http://localhost:8080" + testCase.path);
                status = response.getStatusCode();
            }

            if (status == testCase.expectedStatus) {
                System.out.println("✓ " + status);
                passed++;

                // 额外信息
                if (status == 301 || status == 302) {
                    System.out.println("  → 重定向正常");
                }
            } else {
                System.out.println("✗ 期望" + testCase.expectedStatus + "，实际" + status);
            }
        }

        System.out.println("\n结果: " + passed + "/" + total + " 通过");

        // 测试304（需要额外处理）
        System.out.print("\n测试 304 Not Modified ... ");
        if (test304()) {
            System.out.println("✓ 304 功能正常");
            passed++;
            total++;
        }

        System.out.println("\n最终结果: " + passed + "/" + total + " 通过");
    }

    private int sendPutRequest(String path) {
        try {
            Socket socket = new Socket("localhost", 8080);
            socket.setSoTimeout(5000);

            OutputStream output = socket.getOutputStream();
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(socket.getInputStream()));

            String request = "PUT " + path + " HTTP/1.1\r\n" +
                    "Host: localhost:8080\r\n" +
                    "Connection: close\r\n" +
                    "Content-Length: 0\r\n" +
                    "\r\n";

            output.write(request.getBytes());
            output.flush();

            // 读取状态行
            String statusLine = reader.readLine();
            socket.close();

            if (statusLine != null && statusLine.startsWith("HTTP/")) {
                String[] parts = statusLine.split(" ");
                if (parts.length >= 2) {
                    return Integer.parseInt(parts[1]);
                }
            }
        } catch (Exception e) {
            System.err.println("发送PUT请求失败: " + e.getMessage());
        }
        return 0;
    }

    private boolean test304() {
        try {
            // 1. 先正常获取文件
            HttpResponse response = client.get("http://localhost:8080/test.txt");
            if (response.getStatusCode() != 200) {
                System.out.println("无法获取文件");
                return false;
            }

            String lastModified = response.getHeaders().get("Last-Modified");
            if (lastModified == null) {
                System.out.println("文件没有Last-Modified头");
                return false;
            }

            // 2. 使用If-Modified-Since发送请求
            Socket socket = new Socket("localhost", 8080);
            socket.setSoTimeout(5000);

            OutputStream output = socket.getOutputStream();
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(socket.getInputStream()));

            String request = "GET /test.txt HTTP/1.1\r\n" +
                    "Host: localhost:8080\r\n" +
                    "If-Modified-Since: " + lastModified + "\r\n" +
                    "Connection: close\r\n" +
                    "\r\n";

            output.write(request.getBytes());
            output.flush();

            // 读取响应
            String statusLine = reader.readLine();
            socket.close();

            if (statusLine != null && statusLine.contains("304")) {
                return true;
            } else {
                System.out.println("响应: " + statusLine);
                return false;
            }
        } catch (Exception e) {
            System.out.println("测试失败: " + e.getMessage());
            return false;
        }
    }

    static class TestCase {
        String path;
        int expectedStatus;
        String description;
        String method = "GET";

        TestCase(String path, int expectedStatus, String description) {
            this.path = path;
            this.expectedStatus = expectedStatus;
            this.description = description;
        }
    }

    public static void main(String[] args) {
        try {
            Thread.sleep(800); // 等待服务器启动
            StatusCodeTest test = new StatusCodeTest();
            test.runTests();
        } catch (Exception e) {
            System.err.println("测试错误: " + e.getMessage());
        }
    }
}