
package com.vallabank.backend.account;

import com.vallabank.backend.security.AccountOwnershipGuard;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;
import java.util.function.Consumer;

@Service
public class AccountLifecycleService {

    private final AccountRepository accountRepository;
    private final AccountOwnershipGuard ownershipGuard;
    private final AccountStatusHistoryRepository historyRepository;

    public AccountLifecycleService(
            AccountRepository accountRepository,
            AccountOwnershipGuard ownershipGuard,
            AccountStatusHistoryRepository historyRepository
    ) {
        this.accountRepository = accountRepository;
        this.ownershipGuard = ownershipGuard;
        this.historyRepository = historyRepository;
    }

    @Transactional
    public void blockAccount(UUID accountId) {
        changeStatus(accountId, Account::block);
    }

    @Transactional
    public void unblockAccount(UUID accountId) {
        changeStatus(accountId, Account::unblock);
    }

    @Transactional
    public void closeAccount(UUID accountId) {
        changeStatus(accountId, Account::closeAccount);
    }

    private void changeStatus(
            UUID accountId,
            Consumer<Account> transition
    ) {

        // 1. Verifichiamo che il cliente sia il proprietario.
        ownershipGuard.requireAccountOwner(accountId);

        // 2. Acquisiamo un lock sul conto.
        Account account = accountRepository
                .findByIdForUpdate(accountId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Account not found"
                ));

        // 3. Memorizziamo lo stato prima della modifica.
        String oldStatus = account.getStatus();

        // 4. Applichiamo la transizione del dominio.
        try {
            transition.accept(account);
        } catch (IllegalStateException exception) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    exception.getMessage()
            );
        }

        // 5. Se lo stato non è cambiato, non creiamo eventi.
        String newStatus = account.getStatus();

        if (oldStatus.equals(newStatus)) {
            return;
        }

        // 6. Forziamo Hibernate ad eseguire l'UPDATE.
        accountRepository.flush();

        // 7. Registriamo il cambiamento nella stessa
        //    transazione del conto.
        historyRepository.appendEvent(
                account.getId(),
                account.getCustomer().getId(),
                oldStatus,
                newStatus
        );
    }
}
