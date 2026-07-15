package com.bank.service;

import com.bank.model.BankAccount;
import com.bank.model.Transaction;
import com.bank.model.enums.TransactionType;
import com.bank.repository.AccountRepository;
import com.bank.repository.CustomerRepository;
import com.bank.repository.TransactionRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Generates banking summary reports from in-memory data.
 *
 * <p>All totals use SUCCESS transactions only.
 * Failed transactions are counted for audit but excluded from financial totals.
 * This rule is documented here and displayed in every report that shows money totals.</p>
 *
 * <p>Total balance includes both ACTIVE and CLOSED accounts. This design decision
 * is intentional: a closed account may have had its balance withdrawn to zero
 * before closing, so including closed accounts does not affect the total.
 * The report labels this explicitly to avoid ambiguity.</p>
 */
public class ReportService {

    private final CustomerRepository    customerRepository;
    private final AccountRepository     accountRepository;
    private final TransactionRepository transactionRepository;
    private final TransactionQueryService queryService;

    public ReportService(CustomerRepository    customerRepository,
                         AccountRepository     accountRepository,
                         TransactionRepository transactionRepository,
                         TransactionQueryService queryService) {
        this.customerRepository    = customerRepository;
        this.accountRepository     = accountRepository;
        this.transactionRepository = transactionRepository;
        this.queryService          = queryService;
    }

    /**
     * Builds and returns the complete banking report as a formatted string.
     * Uses a Java text block for section headers where the multi-line literal
     * genuinely improves readability.
     */
    public String generateReport() {
        int totalCustomers = customerRepository.count();
        List<BankAccount> allAccounts = accountRepository.findAll();
        int totalAccounts  = allAccounts.size();

        long savingsCount = allAccounts.stream()
                .filter(a -> a.getAccountType().name().equals("SAVINGS"))
                .count();
        long currentCount = allAccounts.stream()
                .filter(a -> a.getAccountType().name().equals("CURRENT"))
                .count();

        BigDecimal totalBalance = allAccounts.stream()
                .map(BankAccount::getBalance)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        int totalTransactions = transactionRepository.count();

        BigDecimal totalDeposits    = queryService.totalSuccessfulAmount(TransactionType.DEPOSIT);
        BigDecimal totalWithdrawals = queryService.totalSuccessfulAmount(TransactionType.WITHDRAWAL);
        BigDecimal totalTransfers   = queryService.totalSuccessfulAmount(TransactionType.TRANSFER);

        Optional<BankAccount> highestBalanceAccount = allAccounts.stream()
                .max(Comparator.comparing(BankAccount::getBalance));

        List<Transaction> top5 = queryService.topFiveLargestSuccessful();

        Map<LocalDate, Long> perDay = queryService.transactionsPerDay();

        // Text block for the report header — genuine use case for multi-line literal
        String header = """
                ╔══════════════════════════════════════════════════════════╗
                ║           BANKING SYSTEM — SUMMARY REPORT               ║
                ╚══════════════════════════════════════════════════════════╝
                  Note: Financial totals include SUCCESS transactions only.
                  Total balance covers ACTIVE and CLOSED accounts.
                """;

        StringBuilder sb = new StringBuilder(header);

        sb.append("\n  ── CUSTOMERS ─────────────────────────────────────────────\n");
        sb.append("  Total Customers         : ").append(totalCustomers).append("\n");

        sb.append("\n  ── ACCOUNTS ──────────────────────────────────────────────\n");
        sb.append("  Total Accounts          : ").append(totalAccounts).append("\n");
        sb.append("  Savings Accounts        : ").append(savingsCount).append("\n");
        sb.append("  Current Accounts        : ").append(currentCount).append("\n");
        sb.append("  Total Balance (all accs): ").append(formatMoney(totalBalance)).append("\n");

        highestBalanceAccount.ifPresent(a ->
            sb.append("  Highest Balance Account : ")
              .append(a.getAccountNumber())
              .append(" — Balance: ").append(formatMoney(a.getBalance()))
              .append("\n")
        );

        sb.append("\n  ── TRANSACTIONS ──────────────────────────────────────────\n");
        sb.append("  Total Transactions      : ").append(totalTransactions).append("\n");
        sb.append("  Successful Deposits     : ").append(formatMoney(totalDeposits)).append("\n");
        sb.append("  Successful Withdrawals  : ").append(formatMoney(totalWithdrawals)).append("\n");
        sb.append("  Successful Transfers    : ").append(formatMoney(totalTransfers)).append("\n");

        sb.append("\n  ── TOP 5 LARGEST SUCCESSFUL TRANSACTIONS ─────────────────\n");
        if (top5.isEmpty()) {
            sb.append("  (No successful transactions recorded)\n");
        } else {
            int rank = 1;
            for (Transaction tx : top5) {
                sb.append("  #").append(rank++).append(" ")
                  .append(tx.transactionType()).append(" ")
                  .append(formatMoney(tx.amount()))
                  .append(" [").append(tx.transactionId(), 0, 8).append("...]")
                  .append(" on ").append(tx.transactionDateTime().toLocalDate())
                  .append("\n");
            }
        }

        sb.append("\n  ── TRANSACTIONS PER DAY ──────────────────────────────────\n");
        if (perDay.isEmpty()) {
            sb.append("  (No transactions recorded)\n");
        } else {
            perDay.entrySet().stream()
                    .sorted(Map.Entry.comparingByKey())
                    .forEach(e -> sb.append("  ").append(e.getKey())
                            .append(" : ").append(e.getValue()).append(" transaction(s)\n"));
        }

        sb.append("\n  ──────────────────────────────────────────────────────────\n");
        return sb.toString();
    }

    private String formatMoney(BigDecimal amount) {
        return "₹ " + String.format("%,.2f", amount);
    }
}
