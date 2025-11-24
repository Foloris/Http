package Client;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
/**
 * HTTP客户端主类
 * 支持GET/POST请求，自动处理重定向
 */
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

    /**
     * 初始化默认请求头
     */
    private void initializeDefaultHeaders() {
        defaultHeaders.put("User-Agent", "SimpleHttpClient/1.0");
        defaultHeaders.put("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
        defaultHeaders.put("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8");
        defaultHeaders.put("Accept-Encoding", "identity");
    }

    /**
     * 发送HTTP请求
     */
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

            // 构建并发送请求
            String requestHeaders = buildRequestHeaders(request, urlInfo);
            output.write(requestHeaders.getBytes(StandardCharsets.UTF_8));

            if (request.getBody() != null && !request.getBody().isEmpty()) {
                output.write(request.getBody().getBytes(StandardCharsets.UTF_8));
            }

            output.flush();

            // 读取响应
            HttpResponse response = readResponse(reader);
            socket.close();

            // 处理重定向
            if (followRedirects && (response.getStatusCode() == 301 || response.getStatusCode() == 302)) {
                return handleRedirect(response, request.getUrl(), redirectCount);
            }

            // 处理304 Not Modified
            if (response.getStatusCode() == 304) {
                return handleNotModified(response);
            }

            return response;

        } catch (IOException e) {
            System.err.println("请求失败: " + e.getMessage());
            return new HttpResponse(0, "Request Failed: " + e.getMessage());
        }
    }

    /**
     * 发送GET请求
     */
    public HttpResponse get(String url) {
        HttpRequest request = new HttpRequest("GET", url);
        return sendRequest(request);
    }

    /**
     * 发送POST请求
     */
    public HttpResponse post(String url, String body) {
        HttpRequest request = new HttpRequest("POST", url);
        request.setBody(body);
        request.getHeaders().put("Content-Type", "application/x-www-form-urlencoded");
        return sendRequest(request);
    }

    /**
     * 发送POST表单数据
     */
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

    /**
     * 带自定义头部的GET请求
     */
    public HttpResponse getWithHeaders(String url, Map<String, String> headers) {
        HttpRequest request = new HttpRequest("GET", url);
        request.getHeaders().putAll(headers);
        return sendRequest(request);
    }

    /**
     * 处理重定向
     */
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

        // 处理相对路径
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

    /**
     * 处理304 Not Modified
     */
    private HttpResponse handleNotModified(HttpResponse response) {
        System.out.println("资源未修改，使用缓存");
        // 在实际应用中，这里应该返回缓存的响应
        return response;
    }

    /**
     * 解析URL
     */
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

    /**
     * 构建请求头
     */
    private String buildRequestHeaders(HttpRequest request, URLInfo urlInfo) {
        StringBuilder headers = new StringBuilder();

        // 请求行
        headers.append(request.getMethod())
                .append(" ")
                .append(urlInfo.getPath())
                .append(urlInfo.getQuery() != null ? "?" + urlInfo.getQuery() : "")
                .append(" HTTP/1.1\r\n");

        // Host头部
        headers.append("Host: ").append(urlInfo.getHost());
        if (urlInfo.getPort() != 80 && urlInfo.getPort() != 443) {
            headers.append(":").append(urlInfo.getPort());
        }
        headers.append("\r\n");

        // 默认头部
        for (Map.Entry<String, String> header : defaultHeaders.entrySet()) {
            headers.append(header.getKey()).append(": ").append(header.getValue()).append("\r\n");
        }

        // 自定义头部
        for (Map.Entry<String, String> header : request.getHeaders().entrySet()) {
            headers.append(header.getKey()).append(": ").append(header.getValue()).append("\r\n");
        }

        // Cookie
        String cookieHeader = cookieManager.getCookieHeader(urlInfo.getHost(), urlInfo.getPath());        if (!cookieHeader.isEmpty()) {
            headers.append("Cookie: ").append(cookieHeader).append("\r\n");
        }

        // 请求体相关头部
        if (request.getBody() != null && !request.getBody().isEmpty()) {
            headers.append("Content-Length: ").append(request.getBody().getBytes(StandardCharsets.UTF_8).length).append("\r\n");
        }

        headers.append("Connection: close\r\n");
        headers.append("\r\n"); // 空行结束头部

        return headers.toString();
    }

    /**
     * 读取响应
     */
    private HttpResponse readResponse(BufferedReader reader) throws IOException {
        // 读取状态行
        String statusLine = reader.readLine();
        if (statusLine == null) {
            return new HttpResponse(0, "No Response");
        }

        String[] statusParts = statusLine.split(" ", 3);
        int statusCode = Integer.parseInt(statusParts[1]);
        String statusMessage = statusParts.length > 2 ? statusParts[2] : "";

        HttpResponse response = new HttpResponse(statusCode, statusMessage);

        // 读取响应头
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

                // 处理Set-Cookie
                if ("Set-Cookie".equalsIgnoreCase(key)) {
                    cookieManager.parseSetCookie(value);
                }
            }
        }

        // 读取响应体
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
            // 分块读取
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

    /**
     * 交互式命令行界面
     */
    public void interactiveMode() {
        Scanner scanner = new Scanner(System.in);

        System.out.println("=== HTTP客户端交互模式 ===");
        System.out.println("支持命令: GET, POST, REGISTER, LOGIN, PROFILE, EXIT");

        while (true) {
            System.out.print("\nhttp> ");
            String input = scanner.nextLine().trim();

            if (input.isEmpty()) continue;

            String[] parts = input.split(" ", 2);
            String command = parts[0].toUpperCase();
            String argument = parts.length > 1 ? parts[1] : "";

            try {
                switch (command) {
                    case "GET":
                        handleGetCommand(argument);
                        break;
                    case "POST":
                        handlePostCommand(argument);
                        break;
                    case "REGISTER":
                        handleRegisterCommand(scanner);
                        break;
                    case "LOGIN":
                        handleLoginCommand(scanner);
                        break;
                    case "PROFILE":
                        handleProfileCommand();
                        break;
                    case "EXIT":
                        System.out.println("再见!");
                        return;
                    case "HELP":
                        showHelp();
                        break;
                    default:
                        System.out.println("未知命令: " + command);
                        showHelp();
                }
            } catch (Exception e) {
                System.err.println("命令执行失败: " + e.getMessage());
            }
        }
    }

    private void handleGetCommand(String url) {
        if (url.isEmpty()) {
            System.out.println("用法: GET <URL>");
            return;
        }

        if (!url.startsWith("http")) {
            url = "http://localhost:8080" + (url.startsWith("/") ? url : "/" + url);
        }

        HttpResponse response = get(url);
        displayResponse(response);
    }

    private void handlePostCommand(String argument) {
        String[] parts = argument.split(" ", 2);
        if (parts.length < 2) {
            System.out.println("用法: POST <URL> <数据>");
            return;
        }

        String url = parts[0];
        String body = parts[1];

        if (!url.startsWith("http")) {
            url = "http://localhost:8080" + (url.startsWith("/") ? url : "/" + url);
        }

        HttpResponse response = post(url, body);
        displayResponse(response);
    }

    private void handleRegisterCommand(Scanner scanner) {
        System.out.print("用户名: ");
        String username = scanner.nextLine();
        System.out.print("密码: ");
        String password = scanner.nextLine();
        System.out.print("昵称: ");
        String nickname = scanner.nextLine();

        Map<String, String> formData = new HashMap<>();
        formData.put("username", username);
        formData.put("password", password);
        formData.put("nickname", nickname);

        HttpResponse response = postForm("http://localhost:8080/register", formData);
        displayResponse(response);
    }

    private void handleLoginCommand(Scanner scanner) {
        System.out.print("用户名: ");
        String username = scanner.nextLine();
        System.out.print("密码: ");
        String password = scanner.nextLine();

        Map<String, String> formData = new HashMap<>();
        formData.put("username", username);
        formData.put("password", password);

        HttpResponse response = postForm("http://localhost:8080/login", formData);
        displayResponse(response);
    }

    private void handleProfileCommand() {
        HttpResponse response = get("http://localhost:8080/profile");
        displayResponse(response);
    }

    private void showHelp() {
        System.out.println("可用命令:");
        System.out.println("  GET <URL>              - 发送GET请求");
        System.out.println("  POST <URL> <数据>       - 发送POST请求");
        System.out.println("  REGISTER               - 用户注册");
        System.out.println("  LOGIN                  - 用户登录");
        System.out.println("  PROFILE                - 查看个人资料");
        System.out.println("  EXIT                   - 退出程序");
        System.out.println("  HELP                   - 显示帮助");
    }

    private void displayResponse(HttpResponse response) {
        System.out.println("\n=== 响应 ===");
        System.out.println("状态: " + response.getStatusCode() + " " + response.getStatusMessage());

        System.out.println("\n响应头:");
        for (Map.Entry<String, String> header : response.getHeaders().entrySet()) {
            System.out.println("  " + header.getKey() + ": " + header.getValue());
        }

        System.out.println("\n响应体:");
        System.out.println(response.getBody());
    }

    // Getter和Setter方法
    public void setFollowRedirects(boolean followRedirects) {
        this.followRedirects = followRedirects;
    }

    public void setMaxRedirects(int maxRedirects) {
        this.maxRedirects = maxRedirects;
    }

    public static void main(String[] args) {
        HttpClient client = new HttpClient();
        client.interactiveMode();
    }
}
