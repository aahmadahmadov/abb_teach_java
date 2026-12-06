package com.spring_boot.account_ms.service;

import com.spring_boot.account_ms.dto.request.CreateAccountRequest;
import com.spring_boot.account_ms.dto.request.DebitRequest;
import com.spring_boot.account_ms.dto.response.AccountResponse;
import com.spring_boot.account_ms.entity.Account;
import com.spring_boot.account_ms.entity.AccountTransaction;
import com.spring_boot.account_ms.enums.AccountStatus;
import com.spring_boot.account_ms.enums.Currency;
import com.spring_boot.account_ms.enums.ErrorCode;
import com.spring_boot.account_ms.enums.Role;
import com.spring_boot.account_ms.enums.TransactionType;
import com.spring_boot.account_ms.exception.BadRequestException;
import com.spring_boot.account_ms.exception.ConflictException;
import com.spring_boot.account_ms.exception.ForbiddenException;
import com.spring_boot.account_ms.exception.NotFoundException;
import com.spring_boot.account_ms.mapper.AccountMapper;
import com.spring_boot.account_ms.repository.AccountRepository;
import com.spring_boot.account_ms.repository.AccountTransactionRepository;
import com.spring_boot.account_ms.repository.UserRepository;
import com.spring_boot.account_ms.security.AuthUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AccountService {

    private final AccountRepository accountRepository;
    private final AccountTransactionRepository transactionRepository;
    private final UserRepository userRepository;
    private final AccountMapper accountMapper;

    @Transactional
    public AccountResponse create(Long userId, CreateAccountRequest request) {
        Account account = new Account();
        account.setAccountNumber(generateAccountNumber());
        account.setCurrency(request.currency());
        account.setStatus(AccountStatus.ACTIVE);
        account.setUser(userRepository.getReferenceById(userId));

        return accountMapper.toResponse(accountRepository.save(account));
    }

    public List<AccountResponse> getMy(Long userId) {
        return accountMapper.toResponseList(accountRepository.findAllByUserIdOrderByIdAsc(userId));
    }

    public AccountResponse getByAccountNumber(String accountNumber, AuthUser authUser) {
        Account account = findByAccountNumber(accountNumber);
        checkOwner(account, authUser);

        return accountMapper.toResponse(account);
    }

    @Transactional
    public AccountResponse debit(String accountNumber, DebitRequest request) {
        Account account = accountRepository.findWithLockByAccountNumber(accountNumber)
                .orElseThrow(() -> new NotFoundException(ErrorCode.ACCOUNT_NOT_FOUND, accountNumber));

        if (isClosed(request.reference())) {
            throw new ConflictException(ErrorCode.DEBIT_REFERENCE_CLOSED, request.reference());
        }

        Optional<AccountTransaction> previous = transactionRepository.findByReferenceAndType(request.reference(), TransactionType.DEBIT);

        if (previous.isPresent()) {
            checkSameDebit(previous.get(), account, request);
            return accountMapper.toResponse(account);
        }

        if (account.getStatus() != AccountStatus.ACTIVE) {
            throw new BadRequestException(ErrorCode.ACCOUNT_NOT_ACTIVE, accountNumber, account.getStatus());
        }

        if (account.getBalance().compareTo(request.amount()) < 0) {
            throw new BadRequestException(ErrorCode.INSUFFICIENT_BALANCE, accountNumber,
                    formatMoney(account.getBalance(), account.getCurrency()),
                    formatMoney(request.amount(), account.getCurrency()));
        }

        account.setBalance(account.getBalance().subtract(request.amount()));
        saveTransaction(account, request, TransactionType.DEBIT);

        return accountMapper.toResponse(accountRepository.save(account));
    }

    @Transactional
    public AccountResponse reverse(String accountNumber, DebitRequest request) {
        Account account = accountRepository.findWithLockByAccountNumber(accountNumber)
                .orElseThrow(() -> new NotFoundException(ErrorCode.ACCOUNT_NOT_FOUND, accountNumber));

        if (isClosed(request.reference())) {
            return accountMapper.toResponse(account);
        }

        Optional<AccountTransaction> debit = transactionRepository.findByReferenceAndType(request.reference(), TransactionType.DEBIT);
        if (debit.isEmpty()) {
            saveTransaction(account, request, TransactionType.VOID);
            return accountMapper.toResponse(account);
        }

        checkSameDebit(debit.get(), account, request);
        account.setBalance(account.getBalance().add(request.amount()));
        saveTransaction(account, request, TransactionType.REVERSAL);

        return accountMapper.toResponse(accountRepository.save(account));
    }

    private boolean isClosed(String reference) {
        boolean reversed = transactionRepository.findByReferenceAndType(reference, TransactionType.REVERSAL).isPresent();
        boolean voided = transactionRepository.findByReferenceAndType(reference, TransactionType.VOID).isPresent();

        return reversed || voided;
    }

    private void saveTransaction(Account account, DebitRequest request, TransactionType type) {
        AccountTransaction transaction = new AccountTransaction();
        transaction.setAccount(account);
        transaction.setReference(request.reference());
        transaction.setType(type);
        transaction.setAmount(request.amount());
        transaction.setBalanceAfter(account.getBalance());
        transactionRepository.save(transaction);
    }

    private void checkSameDebit(AccountTransaction previous, Account account, DebitRequest request) {
        boolean sameAccount = previous.getAccount().getId().equals(account.getId());
        boolean sameAmount = previous.getAmount().compareTo(request.amount()) == 0;

        if (!sameAccount || !sameAmount) {
            throw new ConflictException(ErrorCode.DEBIT_REFERENCE_CONFLICT, request.reference());
        }
    }

    private Account findByAccountNumber(String accountNumber) {
        return accountRepository.findByAccountNumber(accountNumber)
                .orElseThrow(() -> new NotFoundException(ErrorCode.ACCOUNT_NOT_FOUND, accountNumber));
    }

    private void checkOwner(Account account, AuthUser authUser) {
        if (authUser.role() == Role.ADMIN) {
            return;
        }

        if (!account.getUser().getId().equals(authUser.id())) {
            throw new ForbiddenException(ErrorCode.ACCOUNT_ACCESS_DENIED, account.getAccountNumber());
        }
    }

    private String formatMoney(BigDecimal amount, Currency currency) {
        return amount.setScale(2, RoundingMode.HALF_UP).toPlainString() + " " + currency;
    }

    private String generateAccountNumber() {
        String accountNumber;

        do {
            StringBuilder builder = new StringBuilder("AZ");
            for (int i = 0; i < 16; i++) {
                builder.append(ThreadLocalRandom.current().nextInt(10));
            }
            accountNumber = builder.toString();
        } while (accountRepository.existsByAccountNumber(accountNumber));

        return accountNumber;
    }
}
