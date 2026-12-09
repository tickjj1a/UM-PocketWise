package service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import model.ExpenseTransaction;
import model.RecurringExpense;
import model.StudentUser;
import model.Transaction;

/**
 * AI Financial Advisor for Track 8 (Student Budget & Expense Tracker).
 * 1. Flags unusual expenses using plain-array statistical analysis.
 * 2. Generates personalized savings tips via Gemini API (if GEMINI_API_KEY is set),
 *    with a smart built-in analyzer fallback so demos always work reliably offline or online.
 */
public class AIFinancialAdvisor {

    public static class AdviceResult {
        public final String mode; // "Gemini AI" or "Smart Local Analyzer"
        public final int healthScore; // 0 to 100
        public final String summary;
        public final String[] flaggedExpenses;
        public final int flagCount;
        public final String[] savingsTips;
        public final int tipCount;

        public AdviceResult(String mode, int healthScore, String summary,
                            String[] flaggedExpenses, int flagCount,
                            String[] savingsTips, int tipCount) {
            this.mode = mode;
            this.healthScore = healthScore;
            this.summary = summary;
            this.flaggedExpenses = flaggedExpenses;
            this.flagCount = flagCount;
            this.savingsTips = savingsTips;
            this.tipCount = tipCount;
        }

        public String toJson() {
            StringBuilder sb = new StringBuilder();
            sb.append("{");
            sb.append("\"mode\":\"").append(Transaction.escapeJson(mode)).append("\",");
            sb.append("\"healthScore\":").append(healthScore).append(",");
            sb.append("\"summary\":\"").append(Transaction.escapeJson(summary)).append("\",");
            sb.append("\"flaggedExpenses\":[");
            for (int i = 0; i < flagCount; i++) {
                if (i > 0) sb.append(",");
                sb.append("\"").append(Transaction.escapeJson(flaggedExpenses[i])).append("\"");
            }
            sb.append("],\"savingsTips\":[");
            for (int i = 0; i < tipCount; i++) {
                if (i > 0) sb.append(",");
                sb.append("\"").append(Transaction.escapeJson(savingsTips[i])).append("\"");
            }
            sb.append("]}");
            return sb.toString();
        }
    }

    public AdviceResult analyze(BudgetManager manager, StudentUser student) {
        Transaction[] userTx = manager.getTransactionsByUser(student.getUserId());
        double totalIncome = manager.calculateTotalIncome(student.getUserId());
        double totalExpense = manager.calculateTotalExpense(student.getUserId());
        double monthlyBudget = student.getMonthlyBudget();
        double budgetUsagePct = monthlyBudget > 0 ? (totalExpense / monthlyBudget) * 100.0 : 0.0;

        BudgetManager.CategorySummary catSummary = manager.computeExpenseCategorySummary(student.getUserId());

        // 1. Flag unusual expenses using plain arrays (no HashMap / ArrayList!)
        String[] flags = new String[20];
        int flagCount = 0;

        double nonEssentialTotal = 0.0;
        double recurringAnnualTotal = 0.0;

        for (int i = 0; i < userTx.length; i++) {
            Transaction t = userTx[i];
            if (!(t instanceof ExpenseTransaction)) {
                continue;
            }
            ExpenseTransaction exp = (ExpenseTransaction) t;
            if (!exp.isEssential()) {
                nonEssentialTotal += exp.getAmount();
            }
            if (exp instanceof RecurringExpense) {
                recurringAnnualTotal += ((RecurringExpense) exp).getAnnualProjectedCost();
            }

            // Find category average excluding this single item when count >= 2
            double catTotal = 0.0;
            int catCount = 0;
            for (int c = 0; c < catSummary.length; c++) {
                if (catSummary.categories[c].equalsIgnoreCase(exp.getCategory())) {
                    catTotal = catSummary.totals[c];
                    catCount = catSummary.counts[c];
                    break;
                }
            }

            boolean flagged = false;
            if (catCount >= 2) {
                double otherAvg = (catTotal - exp.getAmount()) / (catCount - 1);
                if (otherAvg > 0 && exp.getAmount() > otherAvg * 2.2) {
                    if (flagCount < flags.length) {
                        flags[flagCount++] = "[" + exp.getId() + "] " + exp.getDescription()
                                + " (RM " + Transaction.formatMoney(exp.getAmount()) + ") is "
                                + String.format("%.1fx", exp.getAmount() / otherAvg)
                                + " higher than your usual " + exp.getCategory()
                                + " average (RM " + Transaction.formatMoney(otherAvg) + ").";
                        flagged = true;
                    }
                }
            }

            if (!flagged && monthlyBudget > 0 && exp.getAmount() >= monthlyBudget * 0.25) {
                if (flagCount < flags.length) {
                    flags[flagCount++] = "[" + exp.getId() + "] " + exp.getDescription()
                            + " (RM " + Transaction.formatMoney(exp.getAmount())
                            + ") consumes " + Math.round((exp.getAmount() / monthlyBudget) * 100.0)
                            + "% of your entire monthly budget in one transaction.";
                }
            }
        }

        // 2. Compute Financial Health Score (0-100)
        int score = 95;
        if (budgetUsagePct > 100.0) score -= 35;
        else if (budgetUsagePct > 80.0) score -= 20;
        else if (budgetUsagePct > 60.0) score -= 10;

        double nonEssentialRatio = totalExpense > 0 ? (nonEssentialTotal / totalExpense) : 0.0;
        if (nonEssentialRatio > 0.50) score -= 20;
        else if (nonEssentialRatio > 0.30) score -= 10;

        score -= Math.min(20, flagCount * 7);
        if (score < 20) score = 20;
        if (score > 100) score = 100;

        String topCategory = catSummary.length > 0 ? catSummary.categories[0] : "None";
        double topCategoryAmount = catSummary.length > 0 ? catSummary.totals[0] : 0.0;

        String summaryText = "You have used " + Math.round(budgetUsagePct)
                + "% of your RM " + Transaction.formatMoney(monthlyBudget)
                + " monthly budget (RM " + Transaction.formatMoney(totalExpense)
                + " spent vs RM " + Transaction.formatMoney(totalIncome)
                + " income). Top spending category: " + topCategory
                + " (RM " + Transaction.formatMoney(topCategoryAmount) + ").";

        // 3. Try live Gemini API if GEMINI_API_KEY is configured
        String apiKey = System.getenv("GEMINI_API_KEY");
        if (apiKey != null && !apiKey.trim().isEmpty()) {
            String[] geminiTips = callGeminiForTips(apiKey.trim(), summaryText, nonEssentialTotal,
                    recurringAnnualTotal, flags, flagCount);
            if (geminiTips != null && geminiTips.length > 0) {
                return new AdviceResult("Gemini Live AI", score, summaryText,
                        flags, flagCount, geminiTips, geminiTips.length);
            }
        }

        // 4. Smart Built-In Local Analyzer Fallback (100% reliable for demos)
        String[] tips = new String[5];
        int tipCount = 0;

        if (catSummary.length > 0) {
            double potentialSave = topCategoryAmount * 0.20;
            tips[tipCount++] = "Trim 20% from your top category (" + topCategory
                    + ") to save RM " + Transaction.formatMoney(potentialSave)
                    + "/month — e.g., swap 1–2 mall outings for UM residential college cafes.";
        }
        if (nonEssentialTotal > 0) {
            tips[tipCount++] = "Non-essential spending is RM " + Transaction.formatMoney(nonEssentialTotal)
                    + " (" + Math.round(nonEssentialRatio * 100.0)
                    + "% of expenses). Setting a weekly 'wants' cap of RM "
                    + Transaction.formatMoney(Math.max(30.0, monthlyBudget * 0.05))
                    + " keeps your savings on track.";
        }
        if (recurringAnnualTotal > 0) {
            tips[tipCount++] = "Your recurring bills project to RM "
                    + Transaction.formatMoney(recurringAnnualTotal)
                    + "/year. Check for student discounts (Spotify/GitHub Student Pack/campus Wi-Fi) to cut recurring costs.";
        }
        if (budgetUsagePct < 70.0) {
            double safeSave = Math.max(50.0, (monthlyBudget - totalExpense) * 0.25);
            tips[tipCount++] = "Great pacing! Consider moving RM "
                    + Transaction.formatMoney(safeSave)
                    + " right now into an emergency savings jar before month-end.";
        } else {
            tips[tipCount++] = "Budget alert: You have RM "
                    + Transaction.formatMoney(Math.max(0.0, monthlyBudget - totalExpense))
                    + " left in your cap. Enable Strict Budget Mode to block accidental overspending.";
        }

        return new AdviceResult("Smart Local Analyzer (AI Ready)", score, summaryText,
                flags, flagCount, tips, tipCount);
    }

    private String[] callGeminiForTips(String apiKey, String summary, double nonEssential,
                                       double recurringAnnual, String[] flags, int flagCount) {
        try {
            StringBuilder prompt = new StringBuilder();
            prompt.append("You are a concise financial coach for a Universiti Malaya student in Malaysia (currency RM). ");
            prompt.append("Based on this summary, give exactly 3 short, practical bullet-free tips separated by || : ");
            prompt.append(summary).append(" Non-essential spend: RM ").append(Transaction.formatMoney(nonEssential));
            prompt.append(". Recurring annual projection: RM ").append(Transaction.formatMoney(recurringAnnual)).append(". ");
            if (flagCount > 0) {
                prompt.append("Flagged unusual expenses: ").append(flags[0]);
            }

            String requestBody = "{\"contents\":[{\"parts\":[{\"text\":\""
                    + Transaction.escapeJson(prompt.toString()) + "\"}]}]}";

            HttpClient client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(6))
                    .build();
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=" + apiKey))
                    .timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                    .build();

            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                return null;
            }
            String extracted = extractFirstTextField(response.body());
            if (extracted == null || extracted.trim().isEmpty()) {
                return null;
            }
            String[] rawParts = extracted.split("\\|\\|");
            String[] cleaned = new String[Math.min(rawParts.length, 4)];
            int count = 0;
            for (int i = 0; i < rawParts.length && count < cleaned.length; i++) {
                String item = rawParts[i].replace("\\n", " ").trim();
                if (!item.isEmpty()) {
                    cleaned[count++] = item;
                }
            }
            if (count == 0) {
                return null;
            }
            String[] exact = new String[count];
            for (int i = 0; i < count; i++) {
                exact[i] = cleaned[i];
            }
            return exact;
        } catch (Exception ignored) {
            return null;
        }
    }

    private String extractFirstTextField(String json) {
        String marker = "\"text\":";
        int idx = json.indexOf(marker);
        if (idx == -1) {
            return null;
        }
        int startQuote = json.indexOf('"', idx + marker.length());
        if (startQuote == -1) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        boolean escape = false;
        for (int i = startQuote + 1; i < json.length(); i++) {
            char c = json.charAt(i);
            if (escape) {
                if (c == 'n') sb.append(' ');
                else sb.append(c);
                escape = false;
            } else if (c == '\\') {
                escape = true;
            } else if (c == '"') {
                break;
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}
