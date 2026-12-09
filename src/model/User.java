package model;

/**
 * Abstract parent class representing a user of UM PocketWise.
 * Demonstrates a second clean inheritance hierarchy (StudentUser vs AdminUser).
 */
public abstract class User {
    protected final String userId;
    protected final String name;

    public User(String userId, String name) {
        this.userId = userId;
        this.name = name;
    }

    public String getUserId() { return userId; }
    public String getName() { return name; }

    public abstract String getRole();
    public abstract String getPermissions();
    public abstract String toFileLine();
    public abstract String toJson();
}
