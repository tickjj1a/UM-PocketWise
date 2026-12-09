package model;

/**
 * Concrete Admin user who monitors campus-wide student spending metrics and exports reports.
 */
public class AdminUser extends User {
    private final String department;

    public AdminUser(String userId, String name, String department) {
        super(userId, name);
        this.department = (department == null || department.trim().isEmpty()) ? "FSKTM" : department.trim();
    }

    public String getDepartment() {
        return department;
    }

    @Override
    public String getRole() {
        return "ADMIN";
    }

    @Override
    public String getPermissions() {
        return "Inspect campus-wide aggregated spending statistics and export summary reports";
    }

    @Override
    public String toFileLine() {
        return "ADMIN|" + Transaction.sanitizePipe(userId) + "|" + Transaction.sanitizePipe(name)
                + "|" + Transaction.sanitizePipe(department);
    }

    @Override
    public String toJson() {
        return "{"
                + "\"userId\":\"" + Transaction.escapeJson(userId) + "\","
                + "\"name\":\"" + Transaction.escapeJson(name) + "\","
                + "\"role\":\"ADMIN\","
                + "\"department\":\"" + Transaction.escapeJson(department) + "\","
                + "\"permissions\":\"" + Transaction.escapeJson(getPermissions()) + "\""
                + "}";
    }
}
