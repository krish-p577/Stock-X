package cs.toronto.edu.Auth;

public class CurrentUser{
    public final int userId;
    public final String email;
    public final String username;

    public CurrentUser(int userId, String email, String username) {
        this.userId = userId;
        this.email = email;
        this.username = username;
    }
}