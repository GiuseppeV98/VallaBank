
package com.vallabank.backend.customer;

import com.vallabank.backend.account.Account;
import com.vallabank.backend.account.AccountRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

@Service
public class CustomerSummaryService {

    private final AccountRepository accountRepository;

    public CustomerSummaryService(
            AccountRepository accountRepository
    ) {
        this.accountRepository = accountRepository;
    }

    @Transactional(readOnly = true)
    public CustomerSummaryResponse getMySummary(
            String authenticatedEmail
    ) {

        // 1. Recuperiamo soltanto i conti del cliente.
        List<Account> accounts =
                accountRepository.findAllByOwnerEmail(
                        authenticatedEmail
                );

        int activeAccounts = 0;

        // 2. Raggruppiamo i saldi per valuta.
        Map<String, CurrencyAccumulator> grouped =
                new TreeMap<>();

        for (Account account : accounts) {

            if ("ACTIVE".equals(account.getStatus())) {
                activeAccounts++;
            }

            String currency = account.getCurrency().strip();

            CurrencyAccumulator accumulator =
                    grouped.computeIfAbsent(
                            currency,
                            key -> new CurrencyAccumulator()
                    );

            accumulator.accounts++;

            accumulator.totalBalance =
                    accumulator.totalBalance.add(
                            account.getBalance()
                    );
        }

        // 3. Convertiamo i risultati in DTO.
        List<CurrencyBalanceResponse> balances =
                new ArrayList<>();

        for (Map.Entry<String, CurrencyAccumulator> entry
                : grouped.entrySet()) {

            CurrencyAccumulator accumulator = entry.getValue();

            balances.add(
                    new CurrencyBalanceResponse(
                            entry.getKey(),
                            accumulator.accounts,
                            accumulator.totalBalance
                    )
            );
        }

        // 4. Restituiamo il riepilogo.
        return new CustomerSummaryResponse(
                accounts.size(),
                activeAccounts,
                List.copyOf(balances)
        );
    }

    private static class CurrencyAccumulator {

        private int accounts = 0;

        private BigDecimal totalBalance =
                new BigDecimal("0.00");
    }
}
