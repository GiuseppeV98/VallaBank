
package com.vallabank.backend.transaction;

import com.vallabank.backend.account.Account;
import com.vallabank.backend.account.AccountRepository;
import com.vallabank.backend.security.AccountOwnershipGuard;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Service
public class TransactionService {

    private final AccountRepository accountRepository;
    private final AccountTransactionRepository transactionRepository;
    private final AccountOwnershipGuard ownershipGuard;

    public TransactionService(
            AccountRepository accountRepository,
            AccountTransactionRepository transactionRepository,
            AccountOwnershipGuard ownershipGuard
    ) {
        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
        this.ownershipGuard = ownershipGuard;
    }

    @Transactional
    public DepositResponse deposit(UUID accountId, BigDecimal amount) {

        ownershipGuard.requireAccountOwner(accountId);

        if (amount == null || amount.signum() <= 0 || amount.scale() > 2) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid deposit amount"
            );
        }

        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Account not found"
                ));

        if (!"ACTIVE".equals(account.getStatus())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Account is not active"
            );
        }

        account.deposit(amount);

        AccountTransaction transaction = new AccountTransaction(
                account,
                amount,
                account.getBalance()
        );

        transactionRepository.save(transaction);

        return new DepositResponse(
                transaction.getId(),
                account.getId(),
                transaction.getTransactionType(),
                transaction.getAmount(),
                transaction.getBalanceAfter(),
                transaction.getCreatedAt()
        );
    }

    @Transactional
    public WithdrawalResponse withdraw(UUID accountId, BigDecimal amount) {

        ownershipGuard.requireAccountOwner(accountId);

        if (amount == null || amount.signum() <= 0 || amount.scale() > 2) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid withdrawal amount"
            );
        }

        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Account not found"
                ));

        if (!"ACTIVE".equals(account.getStatus())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Account is not active"
            );
        }

        if (account.getBalance().compareTo(amount) < 0) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Insufficient funds"
            );
        }

        account.withdraw(amount);

        AccountTransaction transaction = AccountTransaction.withdrawal(
                account,
                amount,
                account.getBalance()
        );

        transactionRepository.save(transaction);

        return new WithdrawalResponse(
                transaction.getId(),
                account.getId(),
                transaction.getTransactionType(),
                transaction.getAmount(),
                transaction.getBalanceAfter(),
                transaction.getCreatedAt()
        );
    }

    @Transactional(readOnly = true)
    public TransactionHistoryResponse getAccountTransactions(
            UUID accountId,
            int page,
            int size
    ) {

        ownershipGuard.requireAccountOwner(accountId);

        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid pagination parameters"
            );
        }

        if (!accountRepository.existsById(accountId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Account not found"
            );
        }

        PageRequest pageable = PageRequest.of(
                page,
                size,
                Sort.by(
                        Sort.Order.desc("createdAt"),
                        Sort.Order.desc("id")
                )
        );

        Page<AccountTransaction> result =
                transactionRepository.findByAccount_Id(
                        accountId,
                        pageable
                );

        List<TransactionItemResponse> transactions =
                result.getContent().stream()
                        .map(transaction -> new TransactionItemResponse(
                                transaction.getId(),
                                transaction.getTransactionType(),
                                transaction.getAmount(),
                                transaction.getBalanceAfter(),
                                transaction.getCreatedAt(),
                                transaction.getTransferId()
                        ))
                        .toList();

        return new TransactionHistoryResponse(
                accountId,
                transactions,
                page,
                size,
                result.getTotalElements(),
                result.getTotalPages()
        );
    }
}
