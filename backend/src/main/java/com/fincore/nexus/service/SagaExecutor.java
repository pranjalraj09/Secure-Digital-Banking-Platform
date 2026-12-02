package com.fincore.nexus.service;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.function.Supplier;

/**
 * Executes individual Saga steps and compensation actions in isolated REQUIRES_NEW transactions
 * so committed steps persist independently and can be explicitly compensated on downstream failure.
 */
@Component
public class SagaExecutor {

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public <T> T executeInNewTransaction(Supplier<T> action) {
        return action.get();
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void runInNewTransaction(Runnable action) {
        action.run();
    }
}

