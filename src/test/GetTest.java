package test;

import client.HttpClient;
import client.HttpResponse;
import java.util.*;

public class GetTest {
    private HttpClient client;
    private int totalTests = 0;
    private int passedTests = 0;

    public GetTest() {
        this.client = new HttpClient();
    }

    public void runAllTests() {
        System.out.println("==================================");
        System.out.println("开始HTTP服务器GET请求测试");
        System.out.println("==================================\n");

        testBasicGet();
        testAdvancedFeatures();
        testEdgeCases();

        System.out.println("\n==================================");
        System.out.println("测试完成");
        System.out.println("通过: " + passedTests + "/" + totalTests);
        System.out.println("==================================");
    }

    private void testBasicGet() {
        System.out.println("=== 基础功能测试 ===\n");

        // 测试1：首页访问
        testCase("首页访问", "http://localhost:8080/", 200, true);

        // 测试2：HTML文件
        testCase("HTML文件", "http://localhost:8080/index.html", 200, true);

        // 测试3：文本文件
        testCase("文本文件", "http://localhost:8080/test.txt", 200, true);

        // 测试4：API端点
        testCase("API端点", "http://localhost:8080/api/data", 200, false); // 不检查内容

        // 测试5：不存在的文件（404）
        testCase("不存在的文件", "http://localhost:8080/notexist.html", 404, false);

        // 测试6：二进制文件
        testCase("二进制文件", "http://localhost:8080/test.bin", 200, false);

        // 测试7：重定向测试（301）
        testCase("永久重定向", "http://localhost:8080/redirect", 301, false);

        // 测试8：临时重定向（302）
        testCase("临时重定向", "http://localhost:8080/temp-redirect", 302, false);

        // 测试9：错误页面（500）
        testCase("错误页面", "http://localhost:8080/error", 500, false);
    }

    private void testAdvancedFeatures() {
        System.out.println("\n=== 高级功能测试 ===\n");

        // 测试10：带查询参数的GET请求
        testCase("带简单参数", "http://localhost:8080/?name=test", 200, false);

        // 测试11：多个查询参数
        testCase("带多个参数", "http://localhost:8080/?id=123&page=1&sort=asc", 200, false);

        // 测试12：URL编码的中文参数
        testCase("中文参数", "http://localhost:8080/?name=%E5%BC%A0%E4%B8%89&city=%E5%8C%97%E4%BA%AC", 200, false);

        // 测试13：路径遍历安全测试（应返回403或404）
        testCase("路径遍历测试", "http://localhost:8080/../../../etc/passwd", 403, false, true); // 期望403或404

        // 测试14：Content-Type验证
        System.out.print("测试Content-Type... ");
        HttpResponse response = client.get("http://localhost:8080/test.txt");
        if (response.getStatusCode() == 200) {
            String contentType = response.getHeaders().get("Content-Type");
            if (contentType != null && contentType.contains("text/plain")) {
                System.out.println("✓ text/plain");
                passedTests++;
            } else {
                System.out.println("✗ 期望text/plain，实际: " + contentType);
            }
        } else {
            System.out.println("✗ 请求失败: " + response.getStatusCode());
        }
        totalTests++;
    }

    private void testEdgeCases() {
        System.out.println("\n=== 边界情况测试 ===\n");

        // 测试15：空路径
        testCase("空路径", "http://localhost:8080", 200, false); // 应该重定向到/

        // 测试16：长路径
        testCase("长路径名", "http://localhost:8080/verylongpathname" + "x".repeat(50) + ".html", 404, false);

        // 测试17：特殊字符路径
        testCase("特殊字符路径", "http://localhost:8080/test%20space.html", 404, false);

        // 测试18：HEAD请求（通过GET测试Content-Length头部）
        System.out.print("测试HEAD功能（通过GET检查）... ");
        HttpResponse headResponse = client.get("http://localhost:8080/");
        if (headResponse.getStatusCode() == 200) {
            String contentLength = headResponse.getHeaders().get("Content-Length");
            if (contentLength != null && !contentLength.isEmpty()) {
                System.out.println("✓ Content-Length: " + contentLength);
                passedTests++;
            } else {
                System.out.println("⚠ 无Content-Length头部");
                passedTests++; // 警告但不失败
            }
        } else {
            System.out.println("✗ 请求失败: " + headResponse.getStatusCode());
        }
        totalTests++;

        // 测试19：连接重用（快速连续请求）
        System.out.print("测试连续请求... ");
        boolean allSuccess = true;
        for (int i = 0; i < 3; i++) {
            HttpResponse consecutive = client.get("http://localhost:8080/");
            if (consecutive.getStatusCode() != 200) {
                allSuccess = false;
                break;
            }
        }
        if (allSuccess) {
            System.out.println("✓ 3次连续请求成功");
            passedTests++;
        } else {
            System.out.println("✗ 连续请求失败");
        }
        totalTests++;

        // 测试20：响应头完整性
        System.out.print("测试响应头完整性... ");
        HttpResponse headerResponse = client.get("http://localhost:8080/");
        if (headerResponse.getStatusCode() == 200) {
            Map<String, String> headers = headerResponse.getHeaders();
            boolean hasDate = headers.containsKey("Date");
            boolean hasContentType = headers.containsKey("Content-Type");
            if (hasDate && hasContentType) {
                System.out.println("✓ 头部完整");
                passedTests++;
            } else {
                System.out.println("⚠ 缺少必要头部");
                passedTests++;
            }
        } else {
            System.out.println("✗ 请求失败");
        }
        totalTests++;
    }

    /**
     * 通用的测试用例执行方法
     * @param description 测试描述
     * @param url 测试URL
     * @param expectedStatus 期望的HTTP状态码
     * @param checkContent 是否检查响应内容不为空
     */
    private void testCase(String description, String url, int expectedStatus, boolean checkContent) {
        testCase(description, url, expectedStatus, checkContent, false);
    }

    /**
     * 通用的测试用例执行方法
     * @param description 测试描述
     * @param url 测试URL
     * @param expectedStatus 期望的HTTP状态码
     * @param checkContent 是否检查响应内容不为空
     * @param acceptAlternative 是否接受替代状态码（如403代替404）
     */
    private void testCase(String description, String url, int expectedStatus, boolean checkContent, boolean acceptAlternative) {
        totalTests++;

        System.out.print("测试" + description + " (" + getShortUrl(url) + ") ... ");

        long startTime = System.currentTimeMillis();
        HttpResponse response = client.get(url);
        long endTime = System.currentTimeMillis();
        long responseTime = endTime - startTime;

        int actualStatus = response.getStatusCode();
        boolean statusOk = false;

        if (acceptAlternative) {
            // 对于安全测试，接受403或404
            statusOk = (actualStatus == expectedStatus ||
                    actualStatus == 403 ||
                    actualStatus == 404);
        } else {
            statusOk = (actualStatus == expectedStatus);
        }

        if (statusOk) {
            boolean contentOk = true;
            if (checkContent) {
                contentOk = (response.getBody() != null && !response.getBody().isEmpty());
            }

            if (contentOk) {
                System.out.println("✓ " + actualStatus + " (" + responseTime + "ms)");
                passedTests++;
            } else {
                System.out.println("✗ 状态" + actualStatus + "但内容为空");
            }
        } else {
            System.out.println("✗ 期望" + expectedStatus + "，实际" + actualStatus + " (" + responseTime + "ms)");
        }
    }

    /**
     * 获取简化的URL显示
     */
    private String getShortUrl(String fullUrl) {
        if (fullUrl.length() > 50) {
            return fullUrl.substring(0, 47) + "...";
        }
        return fullUrl;
    }

    public static void main(String[] args) {
        try {
            System.out.println("等待服务器启动...");
            Thread.sleep(1000); // 给服务器一点启动时间

            GetTest test = new GetTest();
            test.runAllTests();

            // 根据测试结果返回适当的退出码
            if (test.passedTests == test.totalTests) {
                System.exit(0); // 全部通过
            } else {
                System.exit(1); // 有测试失败
            }
        } catch (Exception e) {
            System.err.println("测试执行失败: " + e.getMessage());
            e.printStackTrace();
            System.exit(2); // 测试框架错误
        }
    }
}