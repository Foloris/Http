package Client;

class URLInfo {
    private String protocol;
    private String host;
    private int port;
    private String path;
    private String query;

    public URLInfo(String protocol, String host, int port, String path, String query) {
        this.protocol = protocol;
        this.host = host;
        this.port = port;
        this.path = path;
        this.query = query;
    }

    // Getter方法
    public String getProtocol() { return protocol; }
    public String getHost() { return host; }
    public int getPort() { return port; }
    public String getPath() { return path; }
    public String getQuery() { return query; }
}