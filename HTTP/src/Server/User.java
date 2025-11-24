package Server;

import java.util.Date;

class User {
    private String username;
    private String password;
    private String nickname;
    private Date createTime;

    public User(String username, String password, String nickname) {
        this.username = username;
        this.password = password;
        this.nickname = nickname;
        this.createTime = new Date();
    }

    // Getter方法
    public String getUsername() { return username; }
    public String getPassword() { return password; }
    public String getNickname() { return nickname; }
    public Date getCreateTime() { return createTime; }
}