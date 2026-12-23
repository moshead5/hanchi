package com.hanchi.settlement;

import java.time.LocalDate;

record Settlement(LocalDate businessDate, SettlementStatus status, int attempt) {
}
