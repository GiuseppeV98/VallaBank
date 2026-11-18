
package com.vallabank.backend.account;

import com.vallabank.backend.security.AccountOwnershipGuard;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Service
public class AccountStatusHistoryService {

    private final AccountStatusHistoryRepository historyRepository;
    private final AccountOwnershipGuard ownershipGuard;

    public AccountStatusHistoryService(
            AccountStatusHistoryRepository historyRepository,
            AccountOwnershipGuard ownershipGuard
    ) {
        this.historyRepository = historyRepository;
        this.ownershipGuard = ownershipGuard;
    }

    @Transactional(readOnly = true)
    public AccountStatusHistoryResponse getHistory(
            UUID accountId,
            int page,
            int size
    ) {

        // 1. Verifica dei permessi del cliente.
        ownershipGuard.requireAccountOwner(accountId);

        // 2. Validazione dei parametri.
        if (page < 0 || page > 10000
                || size < 1 || size > 100) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Parametri di paginazione non validi"
            );
        }

        // 3. Calcolo della posizione iniziale.
        long offset = (long) page * size;

        // 4. Recupero degli eventi.
        List<AccountStatusEventResponse> events =
                historyRepository.findLatest(
                        accountId,
                        size,
                        offset
                );

        // 5. Numero totale degli eventi.
        long totalElements =
                historyRepository.countByAccountId(accountId);

        int totalPages = Math.toIntExact(
                (totalElements + size - 1) / size
        );

        // 6. Costruzione della risposta.
        return new AccountStatusHistoryResponse(
                List.copyOf(events),
                page,
                size,
                totalElements,
                totalPages
        );
    }
}
