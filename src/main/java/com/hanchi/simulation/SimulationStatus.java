package com.hanchi.simulation;

/** READY는 서버가 켜진 뒤 아직 실행한 적이 없는 상태다. */
public enum SimulationStatus {
    READY, RUNNING, COMPLETED, FAILED
}
