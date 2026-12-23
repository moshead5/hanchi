package com.hanchi.benchmark;

import java.util.concurrent.ThreadLocalRandom;

enum Scenario {

    /** 모든 계좌에 고르게 흩어진 송금. 같은 계좌를 동시에 건드리는 일이 드물다. */
    SPREAD {
        @Override
        long receiver(long firstId, int accounts, long sender) {
            long receiver;
            do {
                receiver = firstId + ThreadLocalRandom.current().nextInt(accounts);
            } while (receiver == sender);
            return receiver;
        }
    },

    /** 모두가 한 계좌로 보내는 송금. 보내는 계좌는 흩어져 있다. */
    HOT {
        @Override
        long receiver(long firstId, int accounts, long sender) {
            return firstId;
        }
    };

    /** 첫 계좌는 HOT에서 받는 계좌로 쓰므로 두 시나리오 모두 보내는 쪽에서 뺀다. */
    long sender(long firstId, int accounts) {
        return firstId + ThreadLocalRandom.current().nextInt(1, accounts);
    }

    abstract long receiver(long firstId, int accounts, long sender);
}
