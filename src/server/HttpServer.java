package server;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class HttpServer {
    private ServerSocket serverSocket;
    private ExecutorService threadPool;
    private int port;
    private volatile boolean isRunning;

    private static final Map<String, String> MIME_TYPES = new HashMap<>();
    static {
        MIME_TYPES.put("html", "text/html; charset=UTF-8");
        MIME_TYPES.put("htm", "text/html; charset=UTF-8");
        MIME_TYPES.put("txt", "text/plain; charset=UTF-8");
        MIME_TYPES.put("css", "text/css; charset=UTF-8");
        MIME_TYPES.put("js", "application/javascript");
        MIME_TYPES.put("json", "application/json");
        MIME_TYPES.put("png", "image/png");
        MIME_TYPES.put("jpg", "image/jpeg");
        MIME_TYPES.put("jpeg", "image/jpeg");
        MIME_TYPES.put("gif", "image/gif");
        MIME_TYPES.put("ico", "image/x-icon");
        MIME_TYPES.put("bin", "application/octet-stream");
    }

    private static final ConcurrentHashMap<String, Long> fileLastModifiedCache = new ConcurrentHashMap<>();

    public HttpServer(int port) {
        this.port = port;
        this.threadPool = Executors.newFixedThreadPool(10);
    }

    public void start() {
        try {
            serverSocket = new ServerSocket(port);
            isRunning = true;
            System.out.println("HTTP服务器已启动，监听端口: " + port);
            System.out.println("服务器根目录: " + new File(".").getAbsolutePath());

            // 创建示例文件
            createSampleFiles();

            while (isRunning) {
                Socket clientSocket = serverSocket.accept();
                clientSocket.setSoTimeout(5000);
                threadPool.execute(new ClientHandler(clientSocket));
            }
        } catch (IOException e) {
            if (isRunning) {
                e.printStackTrace();
            }
        }
    }

    public void stop() {
        isRunning = false;
        try {
            if (serverSocket != null && !serverSocket.isClosed()) {
                serverSocket.close();
            }
            threadPool.shutdown();
            System.out.println("HTTP服务器已停止");
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void createSampleFiles() {
        try {
            // index.html
            String indexHtml = """
                    <!DOCTYPE html>
                    <html>
                    <head>
                        <title>HTTP Server Test</title>
                        <style>
                            body { font-family: Arial, sans-serif; margin: 40px; }
                            h1 { color: #333; }
                            .test-form { margin: 20px 0; padding: 20px; background: #f5f5f5; border-radius: 5px; }
                            input, textarea { margin: 5px; padding: 8px; width: 300px; }
                            button { padding: 10px 20px; background: #4CAF50; color: white; border: none; border-radius: 5px; }
                        </style>
                    </head>
                    <body>
                        <h1>HTTP Server Test Page</h1>
                        <p>Server is running on port 8080</p>
                        
                        <div class="test-form">
                            <h3>Test POST Form</h3>
                            <form action="/submit" method="post">
                                <div><label>Name: </label><input type="text" name="name" value="Test User"></div>
                                <div><label>Email: </label><input type="email" name="email" value="test@example.com"></div>
                                <div><label>Message: </label><textarea name="message">Test message</textarea></div>
                                <button type="submit">Submit</button>
                            </form>
                        </div>
                        
                        <div class="test-form">
                            <h3>Test Login API</h3>
                            <form action="/api/login" method="post">
                                <div><label>Username: </label><input type="text" name="username" value="admin"></div>
                                <div><label>Password: </label><input type="password" name="password" value="123456"></div>
                                <button type="submit">Login</button>
                            </form>
                        </div>
                        
                        <h3>Test Links:</h3>
                        <ul>
                            <li><a href="/">Home</a></li>
                            <li><a href="/redirect">301 Redirect</a></li>
                            <li><a href="/temp-redirect">302 Redirect</a></li>
                            <li><a href="/api/data">API Data (GET)</a></li>
                            <li><a href="/error">500 Error</a></li>
                            <li><a href="/test.bin">Binary File</a></li>
                        </ul>
                    </body>
                    </html>
                    """;
            Files.writeString(Paths.get("index.html"), indexHtml);

            // test.txt
            Files.writeString(Paths.get("test.txt"), "This is a test text file.\n用于测试的文件。\n");

            System.out.println("示例文件创建完成");
        } catch (IOException e) {
            System.err.println("创建示例文件失败: " + e.getMessage());
        }
    }

    private static class ClientHandler implements Runnable {
        private final Socket clientSocket;

        public ClientHandler(Socket socket) {
            this.clientSocket = socket;
        }

        @Override
        public void run() {
            try (InputStream rawIn = clientSocket.getInputStream();
                 OutputStream rawOut = clientSocket.getOutputStream();
                 BufferedReader reader = new BufferedReader(new InputStreamReader(rawIn, StandardCharsets.UTF_8))) {

                boolean keepAlive = true;

                while (keepAlive) {
                    String requestLine;
                    try {
                        requestLine = reader.readLine();
                    } catch (SocketTimeoutException ste) {
                        break;
                    }

                    if (requestLine == null) {
                        break;
                    }

                    if (requestLine.isEmpty()) {
                        continue;
                    }

                    System.out.println("收到请求: " + requestLine);

                    String[] requestParts = requestLine.split(" ");
                    if (requestParts.length < 3) {
                        sendErrorResponse(rawOut, 400, "Bad Request");
                        break;
                    }

                    String method = requestParts[0];
                    String path = requestParts[1];
                    String httpVersion = requestParts[2];

                    int q = path.indexOf('?');
                    if (q >= 0) path = path.substring(0, q);
                    try {
                        path = URLDecoder.decode(path, StandardCharsets.UTF_8.name());
                    } catch (IllegalArgumentException | UnsupportedEncodingException ignored) {
                    }

                    Map<String, String> headers = new HashMap<>();
                    String headerLine;
                    while (true) {
                        try {
                            headerLine = reader.readLine();
                        } catch (SocketTimeoutException ste) {
                            headerLine = null;
                        }
                        if (headerLine == null || headerLine.isEmpty()) {
                            break;
                        }
                        int colonIndex = headerLine.indexOf(':');
                        if (colonIndex > 0) {
                            String key = headerLine.substring(0, colonIndex).trim().toLowerCase();
                            String value = headerLine.substring(colonIndex + 1).trim();
                            headers.put(key, value);
                        }
                    }

                    String body = null;
                    if ("POST".equalsIgnoreCase(method) && headers.containsKey("content-length")) {
                        int contentLength = 0;
                        try {
                            contentLength = Integer.parseInt(headers.get("content-length"));
                        } catch (NumberFormatException ignored) {
                        }
                        if (contentLength > 0) {
                            char[] bodyChars = new char[contentLength];
                            int read = 0;
                            while (read < contentLength) {
                                int r = reader.read(bodyChars, read, contentLength - read);
                                if (r == -1) break;
                                read += r;
                            }
                            body = new String(bodyChars, 0, Math.max(0, read));
                        } else {
                            body = "";
                        }
                    }

                    try {
                        switch (method.toUpperCase()) {
                            case "GET":
                                handleGetRequest(rawOut, path, headers, httpVersion);
                                break;
                            case "POST":
                                handlePostRequest(rawOut, path, headers, body, httpVersion);
                                break;
                            case "HEAD":
                                handleHeadRequest(rawOut, path, headers, httpVersion);
                                break;
                            default:
                                sendErrorResponse(rawOut, 405, "Method Not Allowed");
                                break;
                        }
                    } catch (IOException e) {
                        try {
                            sendErrorResponse(rawOut, 500, "Internal Server Error");
                        } catch (IOException ex) {
                        }
                        break;
                    }

                    String connectionHeader = headers.getOrDefault("connection", "");
                    if ("close".equalsIgnoreCase(connectionHeader)) {
                        keepAlive = false;
                    } else if ("HTTP/1.0".equalsIgnoreCase(httpVersion) && !"keep-alive".equalsIgnoreCase(connectionHeader)) {
                        keepAlive = false;
                    } else {
                        keepAlive = true;
                    }
                }
            } catch (IOException e) {
                System.err.println("处理请求时发生错误: " + e.getMessage());
            } finally {
                try {
                    clientSocket.close();
                } catch (IOException e) {
                    System.err.println("关闭socket时发生错误: " + e.getMessage());
                }
            }
        }

        private void handleGetRequest(OutputStream output, String path,
                                      Map<String, String> headers, String httpVersion) throws IOException {
            if ("/redirect".equals(path)) {
                sendRedirectResponse(output, 301, "/index.html");
                return;
            }

            if ("/temp-redirect".equals(path)) {
                sendRedirectResponse(output, 302, "/index.html");
                return;
            }

            if ("/error".equals(path)) {
                sendErrorResponse(output, 500, "Internal Server Error");
                return;
            }

            if ("/api/data".equals(path)) {
                String jsonResponse = "{\"status\":\"success\",\"message\":\"API响应成功\",\"data\":[1,2,3]}";
                sendJsonResponse(output, jsonResponse, httpVersion);
                return;
            }

            if ("/test.bin".equals(path)) {
                byte[] binaryData = new byte[100];
                for (int i = 0; i < binaryData.length; i++) {
                    binaryData[i] = (byte) i;
                }

                PrintWriter writer = new PrintWriter(new OutputStreamWriter(output, StandardCharsets.UTF_8), false);
                writer.print(httpVersion + " 200 OK\r\n");
                writer.print("Date: " + formatHttpDate(System.currentTimeMillis()) + "\r\n");
                writer.print("Content-Type: application/octet-stream\r\n");
                writer.print("Content-Length: " + binaryData.length + "\r\n");
                writer.print("Connection: close\r\n");
                writer.print("\r\n");
                writer.flush();

                output.write(binaryData);
                output.flush();
                return;
            }

            if ("/".equals(path) || "".equals(path)) {
                path = "/index.html";
            }

            Path root = Paths.get(".").toAbsolutePath().normalize();
            Path requested = root.resolve(path.startsWith("/") ? path.substring(1) : path).normalize();
            if (!requested.startsWith(root)) {
                sendErrorResponse(output, 403, "Forbidden");
                return;
            }

            File file = requested.toFile();
            if (!file.exists() || !file.isFile()) {
                sendErrorResponse(output, 404, "Not Found");
                return;
            }

            long lastModified = file.lastModified();

            if (headers.containsKey("if-modified-since")) {
                long ims = parseHttpDate(headers.get("if-modified-since"));
                if (ims > 0) {
                    if ((lastModified / 1000) <= (ims / 1000)) {
                        sendNotModifiedResponse(output, lastModified);
                        return;
                    }
                }
            }

            byte[] fileContent;
            try {
                fileContent = Files.readAllBytes(requested);
                fileLastModifiedCache.put(path, lastModified);
            } catch (IOException e) {
                sendErrorResponse(output, 500, "Error reading file");
                return;
            }

            String mimeType = getMimeType(file.getName());

            PrintWriter writer = new PrintWriter(new OutputStreamWriter(output, StandardCharsets.UTF_8), false);
            writer.print(httpVersion + " 200 OK\r\n");
            writer.print("Date: " + formatHttpDate(System.currentTimeMillis()) + "\r\n");
            writer.print("Content-Type: " + mimeType + "\r\n");
            writer.print("Content-Length: " + fileContent.length + "\r\n");
            writer.print("Last-Modified: " + formatHttpDate(lastModified) + "\r\n");
            writer.print("Connection: keep-alive\r\n");
            writer.print("\r\n");
            writer.flush();

            output.write(fileContent);
            output.flush();
        }

        private void handlePostRequest(OutputStream output, String path,
                                       Map<String, String> headers, String body,
                                       String httpVersion) throws IOException {
            if ("/submit".equals(path)) {
                Map<String, String> params = parseFormData(body);

                StringBuilder responseHtml = new StringBuilder();
                responseHtml.append("<!DOCTYPE html>\n");
                responseHtml.append("<html>\n");
                responseHtml.append("<head>\n");
                responseHtml.append("    <title>表单提交结果</title>\n");
                responseHtml.append("    <style>\n");
                responseHtml.append("        body { font-family: Arial, sans-serif; margin: 40px; }\n");
                responseHtml.append("        h1 { color: #4CAF50; }\n");
                responseHtml.append("        .result { background: #f9f9f9; padding: 20px; border-radius: 5px; margin: 20px 0; }\n");
                responseHtml.append("        ul { list-style-type: none; padding: 0; }\n");
                responseHtml.append("        li { padding: 8px 0; border-bottom: 1px solid #eee; }\n");
                responseHtml.append("        a { color: #4CAF50; text-decoration: none; }\n");
                responseHtml.append("        a:hover { text-decoration: underline; }\n");
                responseHtml.append("    </style>\n");
                responseHtml.append("</head>\n");
                responseHtml.append("<body>\n");
                responseHtml.append("    <h1>表单提交成功</h1>\n");
                responseHtml.append("    <div class=\"result\">\n");
                responseHtml.append("        <p>收到的数据：</p>\n");
                responseHtml.append("        <ul>\n");

                if (params.isEmpty()) {
                    responseHtml.append("            <li>没有收到任何数据</li>\n");
                } else {
                    for (Map.Entry<String, String> entry : params.entrySet()) {
                        String escapedKey = escapeHtml(entry.getKey());
                        String escapedValue = escapeHtml(entry.getValue());
                        responseHtml.append("            <li><strong>")
                                .append(escapedKey)
                                .append(":</strong> ")
                                .append(escapedValue.isEmpty() ? "(空)" : escapedValue)
                                .append("</li>\n");
                    }
                }

                responseHtml.append("        </ul>\n");
                responseHtml.append("    </div>\n");
                responseHtml.append("    <p><a href='/'>返回首页</a></p>\n");
                responseHtml.append("</body>\n");
                responseHtml.append("</html>\n");

                sendHtmlResponse(output, responseHtml.toString(), httpVersion);
                return;
            }

            if ("/api/login".equals(path)) {
                Map<String, String> params = parseFormData(body);
                String username = params.get("username");
                String password = params.get("password");

                String jsonResponse;
                if (username != null && password != null &&
                        username.equals("admin") && password.equals("123456")) {
                    jsonResponse = "{\"status\":\"success\",\"message\":\"登录成功\",\"user\":{\"username\":\"admin\",\"role\":\"administrator\"}}";
                } else {
                    jsonResponse = "{\"status\":\"error\",\"message\":\"用户名或密码错误\",\"code\":401}";
                }

                sendJsonResponse(output, jsonResponse, httpVersion);
                return;
            }

            sendErrorResponse(output, 404, "Not Found");
        }

        private void sendHtmlResponse(OutputStream output, String html, String httpVersion) throws IOException {
            byte[] responseBytes = html.getBytes(StandardCharsets.UTF_8);

            PrintWriter writer = new PrintWriter(new OutputStreamWriter(output, StandardCharsets.UTF_8), false);
            writer.print(httpVersion + " 200 OK\r\n");
            writer.print("Date: " + formatHttpDate(System.currentTimeMillis()) + "\r\n");
            writer.print("Content-Type: text/html; charset=UTF-8\r\n");
            writer.print("Content-Length: " + responseBytes.length + "\r\n");
            writer.print("Connection: keep-alive\r\n");
            writer.print("\r\n");
            writer.flush();

            output.write(responseBytes);
            output.flush();
        }

        private String escapeJson(String input) {
            if (input == null) return "";
            return input.replace("\\", "\\\\")
                    .replace("\"", "\\\"")
                    .replace("\n", "\\n")
                    .replace("\r", "\\r")
                    .replace("\t", "\\t");
        }

        private void handleHeadRequest(OutputStream output, String path,
                                       Map<String, String> headers, String httpVersion) throws IOException {
            if ("/".equals(path) || "".equals(path)) {
                path = "/index.html";
            }

            Path root = Paths.get(".").toAbsolutePath().normalize();
            Path requested = root.resolve(path.startsWith("/") ? path.substring(1) : path).normalize();

            if (!requested.startsWith(root)) {
                sendErrorResponse(output, 403, "Forbidden");
                return;
            }

            File file = requested.toFile();
            String mimeType = getMimeType(file.getName());

            PrintWriter writer = new PrintWriter(new OutputStreamWriter(output, StandardCharsets.UTF_8), false);

            if (file.exists() && file.isFile()) {
                writer.print(httpVersion + " 200 OK\r\n");
                writer.print("Date: " + formatHttpDate(System.currentTimeMillis()) + "\r\n");
                writer.print("Content-Type: " + mimeType + "\r\n");
                writer.print("Content-Length: " + file.length() + "\r\n");
                writer.print("Last-Modified: " + formatHttpDate(file.lastModified()) + "\r\n");
            } else {
                writer.print(httpVersion + " 404 Not Found\r\n");
            }

            writer.print("Connection: keep-alive\r\n");
            writer.print("\r\n");
            writer.flush();
        }

        private void sendJsonResponse(OutputStream output, String json, String httpVersion) throws IOException {
            byte[] responseBytes = json.getBytes(StandardCharsets.UTF_8);

            PrintWriter writer = new PrintWriter(new OutputStreamWriter(output, StandardCharsets.UTF_8), false);
            writer.print(httpVersion + " 200 OK\r\n");
            writer.print("Date: " + formatHttpDate(System.currentTimeMillis()) + "\r\n");
            writer.print("Content-Type: application/json; charset=UTF-8\r\n");
            writer.print("Content-Length: " + responseBytes.length + "\r\n");
            writer.print("Connection: keep-alive\r\n");
            writer.print("\r\n");
            writer.flush();

            output.write(responseBytes);
            output.flush();
        }

        private void sendErrorResponse(OutputStream output, int statusCode, String statusMessage) throws IOException {
            String html = "<html><body><h1>" + statusCode + " " + statusMessage + "</h1></body></html>";
            byte[] content = html.getBytes(StandardCharsets.UTF_8);

            PrintWriter writer = new PrintWriter(new OutputStreamWriter(output, StandardCharsets.UTF_8), false);
            writer.print("HTTP/1.1 " + statusCode + " " + statusMessage + "\r\n");
            writer.print("Date: " + formatHttpDate(System.currentTimeMillis()) + "\r\n");
            writer.print("Content-Type: text/html; charset=UTF-8\r\n");
            writer.print("Content-Length: " + content.length + "\r\n");
            writer.print("Connection: close\r\n");
            writer.print("\r\n");
            writer.flush();

            output.write(content);
            output.flush();
        }

        private void sendRedirectResponse(OutputStream output, int statusCode, String location) throws IOException {
            PrintWriter writer = new PrintWriter(new OutputStreamWriter(output, StandardCharsets.UTF_8), false);
            writer.print("HTTP/1.1 " + statusCode + " " + (statusCode == 301 ? "Moved Permanently" : "Found") + "\r\n");
            writer.print("Date: " + formatHttpDate(System.currentTimeMillis()) + "\r\n");
            writer.print("Location: " + location + "\r\n");
            writer.print("Content-Length: 0\r\n");
            writer.print("Connection: keep-alive\r\n");
            writer.print("\r\n");
            writer.flush();
        }

        private void sendNotModifiedResponse(OutputStream output, long lastModified) throws IOException {
            PrintWriter writer = new PrintWriter(new OutputStreamWriter(output, StandardCharsets.UTF_8), false);
            writer.print("HTTP/1.1 304 Not Modified\r\n");
            writer.print("Date: " + formatHttpDate(System.currentTimeMillis()) + "\r\n");
            writer.print("Last-Modified: " + formatHttpDate(lastModified) + "\r\n");
            writer.print("Content-Length: 0\r\n");
            writer.print("Connection: keep-alive\r\n");
            writer.print("\r\n");
            writer.flush();
        }

        private Map<String, String> parseFormData(String formData) {
            Map<String, String> params = new HashMap<>();
            if (formData == null || formData.isEmpty()) {
                return params;
            }

            String[] pairs = formData.split("&");
            for (String pair : pairs) {
                String[] keyValue = pair.split("=", 2);
                if (keyValue.length >= 1) {
                    try {
                        String key = URLDecoder.decode(keyValue[0], StandardCharsets.UTF_8.name());
                        String value = keyValue.length == 2 ? URLDecoder.decode(keyValue[1], StandardCharsets.UTF_8.name()) : "";
                        params.put(key, value);
                    } catch (UnsupportedEncodingException ignored) {
                    }
                }
            }
            return params;
        }

        private String getMimeType(String fileName) {
            int dotIndex = fileName.lastIndexOf('.');
            if (dotIndex > 0 && dotIndex < fileName.length() - 1) {
                String extension = fileName.substring(dotIndex + 1).toLowerCase();
                return MIME_TYPES.getOrDefault(extension, "application/octet-stream");
            }
            return "application/octet-stream";
        }

        private String formatHttpDate(long timestamp) {
            ZonedDateTime zdt = ZonedDateTime.ofInstant(Instant.ofEpochMilli(timestamp), ZoneId.of("GMT"));
            return DateTimeFormatter.RFC_1123_DATE_TIME.withLocale(Locale.ENGLISH).format(zdt);
        }

        private long parseHttpDate(String httpDate) {
            if (httpDate == null || httpDate.isEmpty()) return -1L;
            try {
                ZonedDateTime zdt = ZonedDateTime.parse(httpDate, DateTimeFormatter.RFC_1123_DATE_TIME.withLocale(Locale.ENGLISH));
                return zdt.toInstant().toEpochMilli();
            } catch (Exception e) {
                try {
                    Instant inst = Instant.parse(httpDate);
                    return inst.toEpochMilli();
                } catch (Exception ex) {
                    return -1L;
                }
            }
        }

        private String escapeHtml(String s) {
            if (s == null) return "";
            return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                    .replace("\"", "&quot;").replace("'", "&#x27;");
        }
    }

    public static void main(String[] args) {
        try {
            int port = 8080;
            if (args.length > 0) {
                port = Integer.parseInt(args[0]);
            }
            HttpServer server = new HttpServer(port);
            server.start();
        } catch (Exception e) {
            System.err.println("服务器启动失败: " + e.getMessage());
            e.printStackTrace();
        }
    }
}