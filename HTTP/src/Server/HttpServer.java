package Server;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.concurrent.*;

public class HttpServer {
    private ServerSocket serverSocket;
    private ExecutorService threadPool;
    private volatile boolean isRunning;
    private int port;

    // 数据存储
    private Map<String, User> userDatabase;
    private Map<String, String> sessionStore;
    private Map<String, RequestHandler> requestHandlers;

    public HttpServer(int port) {
        this.port = port;
        this.threadPool = Executors.newCachedThreadPool();
        this.userDatabase = new ConcurrentHashMap<>();
        this.sessionStore = new ConcurrentHashMap<>();
        this.requestHandlers = new HashMap<>();
        initializeDefaultUsers();
        initializeRequestHandlers();
    }

    /**
     * 启动HTTP服务器
     */
    public void start() {
        try {
            serverSocket = new ServerSocket(port);
            isRunning = true;
            System.out.println("HTTP服务器启动在端口: " + port);
            System.out.println("Web根目录: " + new File("www").getAbsolutePath());

            while (isRunning) {
                try {
                    Socket clientSocket = serverSocket.accept();
                    // 设置长连接超时
                    clientSocket.setSoTimeout(30000);
                    threadPool.execute(new ClientHandler(clientSocket));
                } catch (SocketException e) {
                    if (isRunning) {
                        System.out.println("服务器Socket异常: " + e.getMessage());
                    }
                }
            }
        } catch (IOException e) {
            System.err.println("服务器启动失败: " + e.getMessage());
        } finally {
            stop();
        }
    }

    /**
     * 停止HTTP服务器
     */
    public void stop() {
        isRunning = false;
        if (threadPool != null) {
            threadPool.shutdown();
            try {
                if (!threadPool.awaitTermination(5, TimeUnit.SECONDS)) {
                    threadPool.shutdownNow();
                }
            } catch (InterruptedException e) {
                threadPool.shutdownNow();
                Thread.currentThread().interrupt();
            }
        }

        if (serverSocket != null) {
            try {
                serverSocket.close();
            } catch (IOException e) {
                System.err.println("关闭服务器Socket失败: " + e.getMessage());
            }
        }
        System.out.println("HTTP服务器已停止");
    }

    /**
     * 添加请求处理器
     */
    public void addHandler(String path, RequestHandler handler) {
        requestHandlers.put(path, handler);
    }

    /**
     * 初始化默认用户
     */
    private void initializeDefaultUsers() {
        userDatabase.put("admin", new User("admin", "admin123", "系统管理员"));
        userDatabase.put("test", new User("test", "test123", "测试用户"));
        System.out.println("初始化默认用户完成");
    }

    /**
     * 初始化请求处理器
     */
    private void initializeRequestHandlers() {
        addHandler("/register", new RequestHandler.RegisterHandler());
        addHandler("/login", new RequestHandler.LoginHandler());
        addHandler("/profile", new RequestHandler.ProfileHandler());
        addHandler("/redirect", new RequestHandler.RedirectHandler());
        addHandler("/moved", new RequestHandler.MovedPermanentlyHandler());
    }

    /**
     * 客户端请求处理类
     */
    private class ClientHandler implements Runnable {
        private Socket clientSocket;

        public ClientHandler(Socket socket) {
            this.clientSocket = socket;
        }

        @Override
        public void run() {
            long startTime = System.currentTimeMillis();
            String clientInfo = clientSocket.getInetAddress().getHostAddress() + ":" + clientSocket.getPort();

            try {
                handleHttpRequest();
            } catch (Exception e) {
                System.err.println("处理客户端请求异常: " + e.getMessage());
            } finally {
                try {
                    clientSocket.close();
                } catch (IOException e) {
                    System.err.println("关闭客户端连接失败: " + e.getMessage());
                }
                long duration = System.currentTimeMillis() - startTime;
                System.out.println("客户端 " + clientInfo + " 处理完成，耗时: " + duration + "ms");
            }
        }

        /**
         * 处理HTTP请求
         */
        private void handleHttpRequest() throws IOException {
            InputStream input = clientSocket.getInputStream();
            OutputStream output = clientSocket.getOutputStream();

            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(input, StandardCharsets.UTF_8));

            // 读取请求行
            String requestLine = reader.readLine();
            if (requestLine == null || requestLine.isEmpty()) {
                return;
            }

            System.out.println("收到请求: " + requestLine);

            // 解析请求
            HttpRequest request = parseRequest(reader, requestLine);
            if (request == null) {
                sendErrorResponse(output, 400, "Bad Request", false);
                return;
            }

            // 处理请求并获取响应
            HttpResponse response = routeRequest(request);

            // 检查Connection头部决定是否保持连接
            boolean keepAlive = "keep-alive".equalsIgnoreCase(
                    request.getHeader("Connection")) ||
                    "HTTP/1.1".equals(request.getVersion());

            // 发送响应
            sendHttpResponse(output, response, keepAlive);
        }

        /**
         * 解析HTTP请求
         */
        private HttpRequest parseRequest(BufferedReader reader, String requestLine) {
            try {
                String[] requestParts = requestLine.split(" ");
                if (requestParts.length < 3) {
                    return null;
                }

                HttpRequest request = new HttpRequest();
                request.setMethod(requestParts[0]);
                request.setPath(requestParts[1]);
                request.setVersion(requestParts[2]);

                // 解析查询参数
                String[] pathParts = request.getPath().split("\\?", 2);
                if (pathParts.length > 1) {
                    request.setPath(pathParts[0]);
                    request.setQueryParams(parseQueryString(pathParts[1]));
                }

                // 解析请求头
                Map<String, String> headers = new HashMap<>();
                String headerLine;
                int contentLength = 0;

                while ((headerLine = reader.readLine()) != null && !headerLine.isEmpty()) {
                    String[] headerParts = headerLine.split(":", 2);
                    if (headerParts.length == 2) {
                        String key = headerParts[0].trim().toLowerCase();
                        String value = headerParts[1].trim();
                        headers.put(key, value);

                        if ("content-length".equals(key)) {
                            contentLength = Integer.parseInt(value);
                        }
                    }
                }
                request.setHeaders(headers);

                // 解析请求体
                if (contentLength > 0) {
                    char[] bodyChars = new char[contentLength];
                    int bytesRead = reader.read(bodyChars);
                    if (bytesRead == contentLength) {
                        String body = new String(bodyChars);
                        request.setBody(body);

                        // 解析表单数据
                        String contentType = headers.get("content-type");
                        if (contentType != null && contentType.contains("application/x-www-form-urlencoded")) {
                            request.setFormData(parseFormData(body));
                        }
                    }
                }

                return request;

            } catch (Exception e) {
                System.err.println("解析请求失败: " + e.getMessage());
                return null;
            }
        }

        /**
         * 解析查询字符串
         */
        private Map<String, String> parseQueryString(String queryString) {
            Map<String, String> params = new HashMap<>();
            if (queryString == null || queryString.isEmpty()) {
                return params;
            }

            String[] pairs = queryString.split("&");
            for (String pair : pairs) {
                String[] keyValue = pair.split("=", 2);
                if (keyValue.length == 2) {
                    try {
                        String key = URLDecoder.decode(keyValue[0], "UTF-8");
                        String value = URLDecoder.decode(keyValue[1], "UTF-8");
                        params.put(key, value);
                    } catch (UnsupportedEncodingException e) {
                        // 使用原始值
                        params.put(keyValue[0], keyValue[1]);
                    }
                }
            }
            return params;
        }

        /**
         * 解析表单数据
         */
        private Map<String, String> parseFormData(String formData) {
            return parseQueryString(formData);
        }

        /**
         * 路由请求到对应的处理器
         */
        private HttpResponse routeRequest(HttpRequest request) {
            try {
                String path = request.getPath();

                // 检查是否有特定的处理器
                RequestHandler specificHandler = requestHandlers.get(path);
                if (specificHandler != null && specificHandler.canHandle(request)) {
                    return specificHandler.handle(request);
                }

                // 默认处理器
                if ("/".equals(path)) {
                    return handleStaticFile("/index.html");
                } else if ("/register".equals(path) && "POST".equals(request.getMethod())) {
                    return handleUserRegistration(request);
                } else if ("/login".equals(path) && "POST".equals(request.getMethod())) {
                    return handleUserLogin(request);
                } else if ("/profile".equals(path)) {
                    return handleUserProfile(request);
                } else if (path.startsWith("/static/") || path.contains(".")) {
                    return handleStaticFile(path);
                } else {
                    return handleStaticFile(path + ".html");
                }

            } catch (Exception e) {
                System.err.println("路由请求失败: " + e.getMessage());
                return createErrorResponse(500, "Internal Server Error");
            }
        }

        /**
         * 处理静态文件请求
         */
        private HttpResponse handleStaticFile(String filePath) {
            try {
                if ("/".equals(filePath)) {
                    filePath = "/index.html";
                }

                // 安全校验，防止路径遍历攻击
                String safePath = filePath.replace("..", "").replace("//", "/");
                Path fullPath = Paths.get("www", safePath).normalize();

                if (!fullPath.startsWith(Paths.get("www").toAbsolutePath())) {
                    return createErrorResponse(403, "Forbidden");
                }

                File file = fullPath.toFile();
                if (!file.exists() || file.isDirectory()) {
                    return createErrorResponse(404, "Not Found");
                }

                // 检查条件请求（If-Modified-Since, If-None-Match）
                HttpResponse conditionalResponse = handleConditionalRequest(file);
                if (conditionalResponse != null) {
                    return conditionalResponse;
                }

                byte[] content = Files.readAllBytes(fullPath);
                String contentType = Mime.getMimeType(file.getName());
                String etag = "\"" + file.lastModified() + "\"";

                HttpResponse response = new HttpResponse(200, "OK");
                response.setBody(content);
                response.setContentType(contentType);
                response.addHeader("ETag", etag);
                response.addHeader("Last-Modified",
                        new Date(file.lastModified()).toString());
                response.addHeader("Cache-Control", "public, max-age=300");

                return response;

            } catch (IOException e) {
                return createErrorResponse(404, "Not Found");
            }
        }

        /**
         * 处理条件请求（304 Not Modified）
         */
        private HttpResponse handleConditionalRequest(File file) {
            // 这里简化实现，实际应该解析请求头
            // 如果文件未修改，返回304
            return null;
        }

        /**
         * 处理用户注册
         */
        private HttpResponse handleUserRegistration(HttpRequest request) {
            try {
                Map<String, String> formData = request.getFormData();
                if (formData == null) {
                    return createErrorResponse(400, "Bad Request - 缺少表单数据");
                }

                String username = formData.get("username");
                String password = formData.get("password");
                String nickname = formData.get("nickname");

                if (username == null || username.trim().isEmpty() ||
                        password == null || password.trim().isEmpty()) {
                    return createErrorResponse(400, "用户名和密码不能为空");
                }

                username = username.trim();
                if (username.length() < 3 || username.length() > 20) {
                    return createErrorResponse(400, "用户名长度必须在3-20位之间");
                }

                if (password.length() < 6) {
                    return createErrorResponse(400, "密码长度至少6位");
                }

                if (userDatabase.containsKey(username)) {
                    return createErrorResponse(409, "用户名已存在");
                }

                // 创建新用户
                User newUser = new User(username, password,
                        nickname != null ? nickname : username);
                userDatabase.put(username, newUser);

                System.out.println("新用户注册: " + username);

                String html = "<html><body>" +
                        "<h1>注册成功</h1>" +
                        "<p>用户名: " + username + "</p>" +
                        "<p>昵称: " + newUser.getNickname() + "</p>" +
                        "<p>注册时间: " + newUser.getCreateTime() + "</p>" +
                        "<a href='/login.html'>立即登录</a> | " +
                        "<a href='/'>返回首页</a>" +
                        "</body></html>";

                HttpResponse response = new HttpResponse(200, "OK");
                response.setBody(html.getBytes(StandardCharsets.UTF_8));
                response.setContentType("text/html; charset=utf-8");
                return response;

            } catch (Exception e) {
                System.err.println("用户注册失败: " + e.getMessage());
                return createErrorResponse(500, "注册失败");
            }
        }

        /**
         * 处理用户登录
         */
        private HttpResponse handleUserLogin(HttpRequest request) {
            try {
                Map<String, String> formData = request.getFormData();
                if (formData == null) {
                    return createErrorResponse(400, "Bad Request - 缺少表单数据");
                }

                String username = formData.get("username");
                String password = formData.get("password");

                if (username == null || password == null) {
                    return createErrorResponse(400, "用户名和密码不能为空");
                }

                User user = userDatabase.get(username.trim());
                if (user == null || !user.getPassword().equals(password)) {
                    return createErrorResponse(401, "用户名或密码错误");
                }

                // 创建session
                String sessionId = generateSessionId();
                sessionStore.put(sessionId, username);

                String html = "<html><body>" +
                        "<h1>登录成功</h1>" +
                        "<p>欢迎回来, " + user.getNickname() + "!</p>" +
                        "<a href='/profile'>查看个人资料</a> | " +
                        "<a href='/'>返回首页</a>" +
                        "</body></html>";

                HttpResponse response = new HttpResponse(200, "OK");
                response.setBody(html.getBytes(StandardCharsets.UTF_8));
                response.setContentType("text/html; charset=utf-8");
                response.addHeader("Set-Cookie",
                        "sessionId=" + sessionId + "; Path=/; HttpOnly");

                System.out.println("用户登录: " + username);
                return response;

            } catch (Exception e) {
                System.err.println("用户登录失败: " + e.getMessage());
                return createErrorResponse(500, "登录失败");
            }
        }

        /**
         * 处理用户资料
         */
        private HttpResponse handleUserProfile(HttpRequest request) {
            String sessionId = extractSessionId(request.getHeaders().get("cookie"));

            if (sessionId == null || !sessionStore.containsKey(sessionId)) {
                HttpResponse response = new HttpResponse(302, "Found");
                response.addHeader("Location", "/login.html");
                return response;
            }

            String username = sessionStore.get(sessionId);
            User user = userDatabase.get(username);

            String html = "<html><body>" +
                    "<h1>个人资料</h1>" +
                    "<p><strong>用户名:</strong> " + user.getUsername() + "</p>" +
                    "<p><strong>昵称:</strong> " + user.getNickname() + "</p>" +
                    "<p><strong>注册时间:</strong> " + user.getCreateTime() + "</p>" +
                    "<br>" +
                    "<a href='/'>返回首页</a> | " +
                    "<a href='javascript:history.back()'>返回上一页</a>" +
                    "</body></html>";

            HttpResponse response = new HttpResponse(200, "OK");
            response.setBody(html.getBytes(StandardCharsets.UTF_8));
            response.setContentType("text/html; charset=utf-8");
            return response;
        }

        /**
         * 生成Session ID
         */
        private String generateSessionId() {
            return UUID.randomUUID().toString().replace("-", "");
        }

        /**
         * 从Cookie中提取Session ID
         */
        private String extractSessionId(String cookieHeader) {
            if (cookieHeader == null) return null;

            String[] cookies = cookieHeader.split(";");
            for (String cookie : cookies) {
                String[] parts = cookie.trim().split("=", 2);
                if (parts.length == 2 && "sessionId".equals(parts[0].trim())) {
                    return parts[1].trim();
                }
            }
            return null;
        }

        /**
         * 发送HTTP响应
         */
        private void sendHttpResponse(OutputStream output, HttpResponse response, boolean keepAlive)
                throws IOException {
            PrintWriter writer = new PrintWriter(
                    new OutputStreamWriter(output, StandardCharsets.UTF_8));

            // 响应行
            writer.println("HTTP/1.1 " + response.getStatusCode() + " " + response.getStatusMessage());

            // 设置响应头
            response.addHeader("Content-Type", response.getContentType());
            response.addHeader("Content-Length", String.valueOf(response.getBody().length));
            response.addHeader("Server", "SimpleHttpServer/1.0");
            response.addHeader("Date", new Date().toString());

            if (keepAlive) {
                response.addHeader("Connection", "keep-alive");
                response.addHeader("Keep-Alive", "timeout=30, max=100");
            } else {
                response.addHeader("Connection", "close");
            }

            // 写入响应头
            for (Map.Entry<String, String> header : response.getHeaders().entrySet()) {
                writer.println(header.getKey() + ": " + header.getValue());
            }

            writer.println(); // 空行分隔头部和主体
            writer.flush();

            // 写入响应体
            output.write(response.getBody());
            output.flush();
        }

        /**
         * 发送错误响应
         */
        private void sendErrorResponse(OutputStream output, int statusCode,
                                       String message, boolean keepAlive) throws IOException {
            HttpResponse response = createErrorResponse(statusCode, message);
            sendHttpResponse(output, response, keepAlive);
        }

        /**
         * 创建错误响应
         */
        private HttpResponse createErrorResponse(int statusCode, String message) {
            String html = "<html><body>" +
                    "<h1>" + statusCode + " " + message + "</h1>" +
                    "<p>抱歉，请求处理过程中出现了错误。</p>" +
                    "<a href='/'>返回首页</a>" +
                    "</body></html>";

            HttpResponse response = new HttpResponse(statusCode, message);
            response.setBody(html.getBytes(StandardCharsets.UTF_8));
            response.setContentType("text/html; charset=utf-8");
            return response;
        }
    }

    public static void main(String[] args) {
        int port = 8080;
        if (args.length > 0) {
            try {
                port = Integer.parseInt(args[0]);
            } catch (NumberFormatException e) {
                System.err.println("无效的端口号，使用默认端口 8080");
            }
        }

        HttpServer server = new HttpServer(port);

        // 添加关闭钩子
        Runtime.getRuntime().addShutdownHook(new Thread(server::stop));

        // 启动服务器
        server.start();
    }
}