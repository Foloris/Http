package Client;

import java.util.HashMap;
import java.util.Map;

class CookieManager {
    private Map<String, String> cookies;

    public CookieManager() {
        this.cookies = new HashMap<>();
    }

    public void parseSetCookie(String setCookieHeader) {
        // 简化实现：只提取第一个cookie的值
        String[] parts = setCookieHeader.split(";");
        if (parts.length > 0) {
            String[] cookieParts = parts[0].split("=", 2);
            if (cookieParts.length == 2) {
                cookies.put(cookieParts[0].trim(), cookieParts[1].trim());
            }
        }
    }

    public String getCookieHeader(String host, String path) {
        if (cookies.isEmpty()) {
            return "";
        }

        StringBuilder cookieHeader = new StringBuilder();
        for (Map.Entry<String, String> cookie : cookies.entrySet()) {
            if (!cookieHeader.isEmpty()) {
                cookieHeader.append("; ");
            }
            cookieHeader.append(cookie.getKey()).append("=").append(cookie.getValue());
        }

        return cookieHeader.toString();
    }

    public void clearCookies() {
        cookies.clear();
    }
}