package model;

/**
 * Abstract parent class representing a user of UM PocketWise.
 * Demonstrates a second clean inheritance hierarchy (StudentUser vs AdminUser).
 */
public abstract class User {
    protected final String userId;
    protected final String name;
    protected final String password;

    public User(String userId, String name) {
        this(userId, name, "1234");
    }

    public User(String userId, String name, String password) {
        this.userId = userId;
        this.name = name;
        this.password = (password == null || password.isEmpty()) ? "1234" : password;
    }

    public String getUserId() { return userId; }
    public String getName() { return name; }
    public String getPassword() { return password; }

    public boolean checkPassword(String candidate) {
        return candidate != null && this.password.equals(candidate);
    }

    public abstract String getRole();
    public abstract String getPermissions();
    public abstract String toFileLine();
    public abstract String toJson();
}
