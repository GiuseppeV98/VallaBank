
package com.vallabank.backend.customer;

import com.vallabank.backend.security.AccountOwnershipGuard;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;

@Service
public class CustomerService {

    private final CustomerRepository customerRepository;
    private final AccountOwnershipGuard ownershipGuard;

    public CustomerService(
            CustomerRepository customerRepository,
            AccountOwnershipGuard ownershipGuard
    ) {
        this.customerRepository = customerRepository;
        this.ownershipGuard = ownershipGuard;
    }

    public Customer createCustomer(Customer customer) {

        ownershipGuard.requireProvisioningAccess();

        return customerRepository.save(customer);
    }

    public Optional<Customer> getCustomerById(UUID id) {

        Optional<Customer> customer = customerRepository.findById(id);

        if (customer.isPresent()) {
            ownershipGuard.requireCustomerOwner(id);
        }

        return customer;
    }
}
