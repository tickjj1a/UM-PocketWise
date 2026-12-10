=====================================================================
UM PocketWise — Student Budget & Expense Tracker (FOP Track 8)
=====================================================================

1. REQUIREMENTS
   - Java JDK 11+ (tested with OpenJDK 25 LTS)
   - No external libraries, no Maven/Gradle, no Node.js required.
   - ZERO java.util.* Collections used anywhere in the Java backend.

2. HOW TO COMPILE & RUN (Windows PowerShell / Terminal)
   From the project root folder (UM_PocketWise):

   Step 1 - Compile all Java classes:
     javac -d out src/exception/*.java src/model/*.java src/service/*.java src/server/*.java src/test/BackendSelfTest.java

   Step 2 - (Optional) Run the automated backend self-tests:
     java -cp out test.BackendSelfTest

   Step 3 - Start the Java Backend + Web GUI Server:
     java -cp out server.AppServer
     (If port 8080 is already in use, pass another port, e.g.: java -cp out server.AppServer 8085)

   Step 4 - Open in your browser:
     http://localhost:8080  (or http://localhost:8085)

   (Optional) Live Gemini AI Mode:
     Set environment variable GEMINI_API_KEY before running Step 3.
     If unset, UM PocketWise automatically uses its Smart Local Analyzer.

3. PROJECT ARCHITECTURE
   - src/model/      : Abstract Transaction -> IncomeTransaction, ExpenseTransaction -> RecurringExpense
                       Abstract User -> StudentUser, AdminUser
   - src/exception/  : InvalidAmountException, BudgetExceededException,
                       TransactionNotFoundException, InvalidDataFormatException, StorageFullException
   - src/service/    : BudgetManager (plain arrays + integer counters),
                       FileStorage (data/users.txt, data/transactions.txt, data/campus_report.txt),
                       AIFinancialAdvisor (unusual expense flagging + savings tips)
   - src/server/     : AppServer (JDK built-in HttpServer serving web/ + REST API)
   - web/            : HTML/CSS/JavaScript GUI communicating with Java via HTTP fetch()
   - data/           : Auto-generated .txt persistence files reloaded on every restart
