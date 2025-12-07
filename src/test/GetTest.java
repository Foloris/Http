package test;

import client.HttpClient;
import client.HttpResponse;
import java.util.*;

public class GetTest {
    private HttpClient client;

    public GetTest() {
        this.client = new HttpClient();
    }

    public void runAllTests() {
        System.out.println("开始GET请求测试...\n");

        testBasicGet();
        testStaticFiles();
        testQueryParameters();

        System.out.println("\nGET请求测试完成");
    }

    private void testBasicGet() {
        System.out.println("=== 基础GET请求 ===");

        String[] urls = {
                "http://localhost:8080/",
                "http://localhost:8080/index.html"
        };

        for (String url : urls) {
            HttpResponse response = client.get(url);
            if (response.getStatusCode() == 200) {
                System.out.println("✓ GET " + url + " -> 200");
            } else {
                System.out.println("✗ GET " + url + " -> " + response.getStatusCode());
            }
        }
    }

    private void testStaticFiles() {
        System.out.println("\n=== 静态文件GET请求 ===");

        String[] files = {
                "/style.css",
                "/script.js",
        };

        for (String file : files) {
            HttpResponse response = client.get("http://localhost:8080" + file);
            if (response.getStatusCode() == 200) {
                String contentType = response.getHeaders().get("Content-Type");
                System.out.println("✓ GET " + file + " -> 200 (" + contentType + ")");
            } else {
                System.out.println("✗ GET " + file + " -> " + response.getStatusCode());
            }
        }
    }

    private void testQueryParameters() {
        System.out.println("\n=== 带查询参数的GET请求 ===");

        String[] queries = {
                "/?name=test",
                "/?id=123&page=1",
                "/?search=hello+world",
                "/?中文=测试"
        };

        for (String query : queries) {
            HttpResponse response = client.get("http://localhost:8080" + query);
            if (response.getStatusCode() == 200) {
                System.out.println("✓ GET " + query + " -> 200");
            } else {
                System.out.println("✗ GET " + query + " -> " + response.getStatusCode());
            }
        }
    }

    public static void main(String[] args) {
        new GetTest().runAllTests();
    }
}