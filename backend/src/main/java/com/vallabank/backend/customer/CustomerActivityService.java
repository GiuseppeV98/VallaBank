
package com.vallabank.backend.customer;

import com.vallabank.backend.transaction.AccountTransaction;
import com.vallabank.backend.transaction.AccountTransactionRepository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class CustomerActivityService {

    private final AccountTransactionRepository transactionRepository;

    public CustomerActivityService(
            AccountTransactionRepository transactionRepository
    ) {
        this.transactionRepository = transactionRepository;
    }

    @Transactional(readOnly = true)
    public CustomerTransactionsResponse getMyTransactions(
            String authenticatedEmail,
            int page,
            int size
    ) {

        // 1. Validazione della paginazione.
        if (page < 0 || page > 10000
                || size < 1 || size > 100) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Parametri di paginazione non validi"
            );
        }

        // 2. Definizione dell'ordinamento.
        PageRequest pageable = PageRequest.of(
                page,
                size,
                Sort.by(
                        Sort.Order.desc("createdAt"),
                        Sort.Order.desc("id")
                )
        );

        // 3. Ricerca dei movimenti del cliente.
        Page<AccountTransaction> result =
                transactionRepository.findAllByCustomerEmail(
                        authenticatedEmail,
                        pageable
                );

        // 4. Conversione delle entità in DTO.
        var transactions = result.getContent()
                .stream()
                .map(transaction -> new CustomerTransactionResponse(
                        transaction.getId(),
                        transaction.getAccount().getId(),
                        transaction.getAccount().getIban(),
                        transaction.getTransactionType(),
                        transaction.getAmount(),
                        transaction.getBalanceAfter(),
                        transaction.getCreatedAt(),
                        transaction.getTransferId()
                ))
                .toList();

        // 5. Costruzione della risposta.
        return new CustomerTransactionsResponse(
                transactions,
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages()
        );
    }
}
