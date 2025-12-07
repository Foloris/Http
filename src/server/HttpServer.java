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

            if ("/".equals(path) || "".equals(path)) {
                path = "/index.html";
            }

            // 添加更多示例端点
            if ("/api/data".equals(path)) {
                sendJsonResponse(output, "{\"status\":\"success\",\"message\":\"API响应成功\"}", httpVersion);
                return;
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

                StringBuilder sb = new StringBuilder();
                sb.append("<html><body><h1>表单提交成功</h1>");
                sb.append("<p>收到的数据：</p>");
                sb.append("<ul>");
                for (Map.Entry<String, String> entry : params.entrySet()) {
                    sb.append("<li>").append(escapeHtml(entry.getKey())).append(": ")
                            .append(escapeHtml(entry.getValue())).append("</li>");
                }
                sb.append("</ul>");
                sb.append("<a href='/'>返回首页</a>");
                sb.append("</body></html>");

                byte[] responseBytes = sb.toString().getBytes(StandardCharsets.UTF_8);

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
            } else if ("/api/login".equals(path)) {
                // 简单的登录API示例
                Map<String, String> params = parseFormData(body);
                String username = params.get("username");
                String password = params.get("password");

                String jsonResponse;
                if ("admin".equals(username) && "123456".equals(password)) {
                    jsonResponse = "{\"status\":\"success\",\"message\":\"登录成功\"}";
                } else {
                    jsonResponse = "{\"status\":\"error\",\"message\":\"用户名或密码错误\"}";
                }

                sendJsonResponse(output, jsonResponse, httpVersion);
            } else {
                sendErrorResponse(output, 404, "Not Found");
            }
        }

        private void handleHeadRequest(OutputStream output, String path,
                                       Map<String, String> headers, String httpVersion) throws IOException {
            // HEAD方法与GET相同，但不返回body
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

            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                System.out.println("\n正在关闭服务器...");
                server.stop();
            }));

            server.start();

        } catch (Exception e) {
            System.err.println("服务器启动失败: " + e.getMessage());
            e.printStackTrace();
        }
    }
}