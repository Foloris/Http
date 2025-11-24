package Server;

interface RequestHandler {
    boolean canHandle(HttpRequest request);
    HttpResponse handle(HttpRequest request);

    class ProfileHandler implements RequestHandler {
        @Override
        public boolean canHandle(HttpRequest request) {
            return "/profile".equals(request.getPath());
        }

        @Override
        public HttpResponse handle(HttpRequest request) {
            // 实现个人资料逻辑
            return null; // 实际在ClientHandler中实现
        }
    }

    class LoginHandler implements RequestHandler {
        @Override
        public boolean canHandle(HttpRequest request) {
            return "/login".equals(request.getPath()) && "POST".equals(request.getMethod());
        }

        @Override
        public HttpResponse handle(HttpRequest request) {
            // 实现登录逻辑
            return null; // 实际在ClientHandler中实现
        }
    }

    class RedirectHandler implements RequestHandler {
        @Override
        public boolean canHandle(HttpRequest request) {
            return "/redirect".equals(request.getPath());
        }

        @Override
        public HttpResponse handle(HttpRequest request) {
            HttpResponse response = new HttpResponse(302, "Found");
            response.addHeader("Location", "/");
            return response;
        }
    }

    class MovedPermanentlyHandler implements RequestHandler {
        @Override
        public boolean canHandle(HttpRequest request) {
            return "/moved".equals(request.getPath());
        }

        @Override
        public HttpResponse handle(HttpRequest request) {
            HttpResponse response = new HttpResponse(301, "Moved Permanently");
            response.addHeader("Location", "/redirect");
            return response;
        }
    }

    class RegisterHandler implements RequestHandler {
        @Override
        public boolean canHandle(HttpRequest request) {
            return "/register".equals(request.getPath()) && "POST".equals(request.getMethod());
        }

        @Override
        public HttpResponse handle(HttpRequest request) {
            // 实现注册逻辑
            return null; // 实际在ClientHandler中实现
        }
    }
}
