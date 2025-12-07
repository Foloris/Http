package client;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class HttpClient {
    private Map<String, String> defaultHeaders;
    private CookieManager cookieManager;
    private int maxRedirects;
    private boolean followRedirects;

    public HttpClient() {
        this.defaultHeaders = new HashMap<>();
        this.cookieManager = new CookieManager();
        this.maxRedirects = 5;
        this.followRedirects = true;
        initializeDefaultHeaders();
    }

    private void initializeDefaultHeaders() {
        defaultHeaders.put("User-Agent", "SimpleHttpClient/1.0");
        defaultHeaders.put("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
        defaultHeaders.put("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8");
        defaultHeaders.put("Accept-Encoding", "identity");
    }

    public HttpResponse sendRequest(HttpRequest request) {
        return sendRequestInternal(request, 0);
    }

    private HttpResponse sendRequestInternal(HttpRequest request, int redirectCount) {
        try {
            URLInfo urlInfo = parseUrl(request.getUrl());

            Socket socket = new Socket();
            socket.connect(new InetSocketAddress(urlInfo.getHost(), urlInfo.getPort()), request.getTimeout());
            socket.setSoTimeout(request.getTimeout());

            OutputStream output = socket.getOutputStream();
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));

            String requestHeaders = buildRequestHeaders(request, urlInfo);
            output.write(requestHeaders.getBytes(StandardCharsets.UTF_8));

            if (request.getBody() != null && !request.getBody().isEmpty()) {
                output.write(request.getBody().getBytes(StandardCharsets.UTF_8));
            }

            output.flush();

            HttpResponse response = readResponse(reader);
            socket.close();

            if (followRedirects && (response.getStatusCode() == 301 || response.getStatusCode() == 302)) {
                return handleRedirect(response, request.getUrl(), redirectCount);
            }

            if (response.getStatusCode() == 304) {
                return handleNotModified(response);
            }

            return response;

        } catch (IOException e) {
            System.err.println("请求失败: " + e.getMessage());
            return new HttpResponse(0, "Request Failed: " + e.getMessage());
        }
    }

    public HttpResponse get(String url) {
        HttpRequest request = new HttpRequest("GET", url);
        return sendRequest(request);
    }

    public HttpResponse post(String url, String body) {
        HttpRequest request = new HttpRequest("POST", url);
        request.setBody(body);
        request.getHeaders().put("Content-Type", "application/x-www-form-urlencoded");
        return sendRequest(request);
    }

    public HttpResponse postForm(String url, Map<String, String> formData) {
        StringBuilder bodyBuilder = new StringBuilder();
        for (Map.Entry<String, String> entry : formData.entrySet()) {
            if (bodyBuilder.length() > 0) {
                bodyBuilder.append("&");
            }
            bodyBuilder.append(URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8))
                    .append("=")
                    .append(URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8));
        }

        return post(url, bodyBuilder.toString());
    }

    private HttpResponse handleRedirect(HttpResponse response, String originalUrl, int redirectCount) {
        if (redirectCount >= maxRedirects) {
            System.err.println("达到重定向限制: " + maxRedirects);
            return response;
        }

        String location = response.getHeaders().get("location");
        if (location == null) {
            return response;
        }

        System.out.println("重定向 " + response.getStatusCode() + " 到: " + location);

        if (!location.startsWith("http")) {
            try {
                URL original = new URL(originalUrl);
                location = original.getProtocol() + "://" + original.getHost() +
                        (original.getPort() != -1 && original.getPort() != 80 ? ":" + original.getPort() : "") +
                        (location.startsWith("/") ? location : "/" + location);
            } catch (MalformedURLException e) {
                System.err.println("无效的重定向URL: " + location);
                return response;
            }
        }

        HttpRequest newRequest = new HttpRequest("GET", location);
        return sendRequestInternal(newRequest, redirectCount + 1);
    }

    private HttpResponse handleNotModified(HttpResponse response) {
        System.out.println("资源未修改，使用缓存");
        return response;
    }

    private URLInfo parseUrl(String url) throws MalformedURLException {
        URL urlObj = new URL(url);
        return new URLInfo(
                urlObj.getProtocol(),
                urlObj.getHost(),
                urlObj.getPort() != -1 ? urlObj.getPort() : urlObj.getDefaultPort(),
                urlObj.getPath().isEmpty() ? "/" : urlObj.getPath(),
                urlObj.getQuery()
        );
    }

    private String buildRequestHeaders(HttpRequest request, URLInfo urlInfo) {
        StringBuilder headers = new StringBuilder();

        headers.append(request.getMethod())
                .append(" ")
                .append(urlInfo.getPath())
                .append(urlInfo.getQuery() != null ? "?" + urlInfo.getQuery() : "")
                .append(" HTTP/1.1\r\n");

        headers.append("Host: ").append(urlInfo.getHost());
        if (urlInfo.getPort() != 80 && urlInfo.getPort() != 443) {
            headers.append(":").append(urlInfo.getPort());
        }
        headers.append("\r\n");

        for (Map.Entry<String, String> header : defaultHeaders.entrySet()) {
            headers.append(header.getKey()).append(": ").append(header.getValue()).append("\r\n");
        }

        for (Map.Entry<String, String> header : request.getHeaders().entrySet()) {
            headers.append(header.getKey()).append(": ").append(header.getValue()).append("\r\n");
        }

        String cookieHeader = cookieManager.getCookieHeader(urlInfo.getHost(), urlInfo.getPath());
        if (!cookieHeader.isEmpty()) {
            headers.append("Cookie: ").append(cookieHeader).append("\r\n");
        }

        if (request.getBody() != null && !request.getBody().isEmpty()) {
            headers.append("Content-Length: ").append(request.getBody().getBytes(StandardCharsets.UTF_8).length).append("\r\n");
        }

        headers.append("Connection: close\r\n");
        headers.append("\r\n");

        return headers.toString();
    }

    private HttpResponse readResponse(BufferedReader reader) throws IOException {
        String statusLine = reader.readLine();
        if (statusLine == null) {
            return new HttpResponse(0, "No Response");
        }

        String[] statusParts = statusLine.split(" ", 3);
        int statusCode = Integer.parseInt(statusParts[1]);
        String statusMessage = statusParts.length > 2 ? statusParts[2] : "";

        HttpResponse response = new HttpResponse(statusCode, statusMessage);

        String headerLine;
        int contentLength = 0;
        while ((headerLine = reader.readLine()) != null && !headerLine.isEmpty()) {
            String[] headerParts = headerLine.split(":", 2);
            if (headerParts.length == 2) {
                String key = headerParts[0].trim();
                String value = headerParts[1].trim();
                response.getHeaders().put(key, value);

                if ("Content-Length".equalsIgnoreCase(key)) {
                    contentLength = Integer.parseInt(value);
                }

                if ("Set-Cookie".equalsIgnoreCase(key)) {
                    cookieManager.parseSetCookie(value);
                }
            }
        }

        if (contentLength > 0) {
            char[] bodyChars = new char[contentLength];
            int totalRead = 0;
            while (totalRead < contentLength) {
                int read = reader.read(bodyChars, totalRead, contentLength - totalRead);
                if (read == -1) break;
                totalRead += read;
            }
            response.setBody(new String(bodyChars, 0, totalRead));
        } else {
            StringBuilder bodyBuilder = new StringBuilder();
            char[] buffer = new char[1024];
            int bytesRead;
            while (reader.ready() && (bytesRead = reader.read(buffer)) != -1) {
                bodyBuilder.append(buffer, 0, bytesRead);
            }
            response.setBody(bodyBuilder.toString());
        }

        return response;
    }

    public static void main(String[] args) {
        HttpClient client = new HttpClient();

        // 测试示例
        System.out.println("=== HTTP客户端测试 ===");

        // 测试GET
        System.out.println("\n1. 测试GET请求:");
        HttpResponse getResponse = client.get("http://localhost:8080/");
        System.out.println("状态码: " + getResponse.getStatusCode());
        System.out.println("响应长度: " + getResponse.getBody().length());

        // 测试POST
        System.out.println("\n2. 测试POST请求:");
        Map<String, String> formData = new HashMap<>();
        formData.put("name", "测试用户");
        formData.put("email", "test@example.com");
        HttpResponse postResponse = client.postForm("http://localhost:8080/submit", formData);
        System.out.println("状态码: " + postResponse.getStatusCode());
        System.out.println("响应包含'success': " + postResponse.getBody().contains("成功"));

        // 测试API登录
        System.out.println("\n3. 测试登录API:");
        Map<String, String> loginData = new HashMap<>();
        loginData.put("username", "admin");
        loginData.put("password", "123456");
        HttpResponse loginResponse = client.postForm("http://localhost:8080/api/login", loginData);
        System.out.println("状态码: " + loginResponse.getStatusCode());
        System.out.println("响应: " + loginResponse.getBody());
    }
}