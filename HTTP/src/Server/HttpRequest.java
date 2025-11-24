package Server;

import java.util.HashMap;
import java.util.Map;

class HttpRequest {
    private String method;
    private String path;
    private String version;
    private Map<String, String> headers;
    private String body;
    private Map<String, String> queryParams;
    private Map<String, String> formData;

    // 构造方法
    public HttpRequest() {
        this.headers = new HashMap<>();
        this.queryParams = new HashMap<>();
        this.formData = new HashMap<>();
    }

    // Getter和Setter方法
    public String getMethod() { return method; }
    public void setMethod(String method) { this.method = method; }

    public String getPath() { return path; }
    public void setPath(String path) { this.path = path; }

    public String getVersion() { return version; }
    public void setVersion(String version) { this.version = version; }

    public Map<String, String> getHeaders() { return headers; }
    public void setHeaders(Map<String, String> headers) { this.headers = headers; }

    public String getBody() { return body; }
    public void setBody(String body) { this.body = body; }

    public Map<String, String> getQueryParams() { return queryParams; }
    public void setQueryParams(Map<String, String> queryParams) { this.queryParams = queryParams; }

    public Map<String, String> getFormData() { return formData; }
    public void setFormData(Map<String, String> formData) { this.formData = formData; }

    public String getHeader(String name) {
        return headers.get(name.toLowerCase());
    }
}