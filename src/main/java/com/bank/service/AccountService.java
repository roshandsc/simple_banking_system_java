package com.bank.service;

import com.bank.exception.AccountClosedException;
import com.bank.exception.AccountNotFoundException;
import com.bank.exception.CustomerNotFoundException;
import com.bank.exception.InvalidTransferException;
import com.bank.model.BankAccount;
import com.bank.model.CurrentAccount;
import com.bank.model.SavingsAccount;
import com.bank.model.enums.AccountStatus;
import com.bank.model.enums.AccountType;
import com.bank.repository.AccountRepository;
import com.bank.repository.CustomerRepository;
import com.bank.repository.MetadataRepository;
import com.bank.util.AccountLockManager;
import com.bank.util.IdGenerator;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Business logic for bank account lifecycle operations.
 *
 * <p>Responsibilities:
 * <ul>
 *   <li>Open new accounts with generated account numbers.</li>
 *   <li>Enforce account ownership rules (customer must exist).</li>
 *   <li>Close accounts (only when balance is zero).</li>
 *   <li>Validate account state before financial operations.</li>
 * </ul>
 * </p>
 */
public class AccountService {

    private final AccountRepository  accountRepository;
    private final CustomerRepository customerRepository;
    private final MetadataRepository metadataRepository;
    private final IdGenerator        idGenerator;
    private final AccountLockManager lockManager;

    public AccountService(AccountRepository  accountRepository,
                          CustomerRepository customerRepository,
                          MetadataRepository metadataRepository,
                          IdGenerator        idGenerator,
                          AccountLockManager lockManager) {
        this.accountRepository  = accountRepository;
        this.customerRepository = customerRepository;
        this.metadataRepository = metadataRepository;
        this.idGenerator        = idGenerator;
        this.lockManager        = lockManager;
    }

    /**
     * Opens a new bank account for an existing customer.
     *
     * @param customerId  must refer to an existing customer
     * @param accountType SAVINGS or CURRENT
     * @return the newly created account
     * @throws CustomerNotFoundException if the customer does not exist
     */
    public BankAccount openAccount(String customerId, AccountType accountType) {
        // Guard: customer must exist before an account can be opened
        if (!customerRepository.existsById(customerId.toUpperCase())) {
            throw new CustomerNotFoundException(customerId);
        }

        // Account number generation is synchronized inside IdGenerator
        String accountNumber = idGenerator.nextAccountNumber(accountType);

        BankAccount account = switch (accountType) {
            case SAVINGS -> new SavingsAccount(
                    accountNumber, customerId.toUpperCase(),
                    BigDecimal.ZERO.setScale(BankAccount.MONEY_SCALE, BankAccount.ROUNDING_MODE),
                    AccountStatus.ACTIVE, LocalDateTime.now());
            case CURRENT -> new CurrentAccount(
                    accountNumber, customerId.toUpperCase(),
                    BigDecimal.ZERO.setScale(BankAccount.MONEY_SCALE, BankAccount.ROUNDING_MODE),
                    AccountStatus.ACTIVE, LocalDateTime.now());
        };

        // Persist the account and updated sequence counters together
        accountRepository.save(account);
        metadataRepository.saveCounters(idGenerator);

        // Initialize the account lock so concurrent transactions are ready
        lockManager.getLock(accountNumber);

        return account;
    }

    /**
     * Finds an account by number.
     *
     * @throws AccountNotFoundException if the account does not exist
     */
    public BankAccount findByAccountNumber(String accountNumber) {
        return accountRepository.findById(accountNumber)
                .orElseThrow(() -> new AccountNotFoundException(accountNumber));
    }

    public Optional<BankAccount> findOptional(String accountNumber) {
        return accountRepository.findById(accountNumber);
    }

    public List<BankAccount> getAccountsForCustomer(String customerId) {
        return accountRepository.findByCustomerId(customerId.toUpperCase());
    }

    public List<BankAccount> getAllAccounts() {
        return accountRepository.findAll();
    }

    /**
     * Closes an account. The account must have a zero balance.
     * The account record is retained in storage — never deleted.
     *
     * @throws AccountNotFoundException if account does not exist
     * @throws AccountClosedException   if account is already closed
     * @throws InvalidTransferException if balance is non-zero
     */
    public void closeAccount(String accountNumber) {
        BankAccount account = findByAccountNumber(accountNumber);

        if (account.isClosed()) {
            throw new AccountClosedException(accountNumber);
        }
        if (!account.hasZeroBalance()) {
            throw new InvalidTransferException(
                    "Account '" + accountNumber + "' cannot be closed with a non-zero balance of "
                    + account.getBalance().toPlainString() + ". Please withdraw all funds first.");
        }

        account.close();
        accountRepository.update(account);
    }

    /**
     * Validates that an account is ACTIVE. Used as a pre-condition guard
     * in TransactionService before acquiring locks.
     *
     * @throws AccountNotFoundException if account does not exist
     * @throws AccountClosedException   if account is CLOSED
     */
    public void requireActive(String accountNumber) {
        BankAccount account = findByAccountNumber(accountNumber);
        if (account.isClosed()) {
            throw new AccountClosedException(accountNumber);
        }
    }

    public int totalAccounts() {
        return accountRepository.count();
    }

    public long countByType(AccountType type) {
        return accountRepository.countByType(type);
    }
}
