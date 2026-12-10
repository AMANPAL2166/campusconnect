package com.campusconnect.collaboration.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

class RequestStatusTest {

    @ParameterizedTest
    @EnumSource(value = RequestStatus.class, names = {"ACCEPTED", "REJECTED", "CANCELLED"})
    void pendingCanMoveToAnyDecision(RequestStatus next) {
        assertThat(RequestStatus.PENDING.canTransitionTo(next)).isTrue();
    }

    @Test
    void pendingCannotStayPending() {
        assertThat(RequestStatus.PENDING.canTransitionTo(RequestStatus.PENDING)).isFalse();
    }

    @ParameterizedTest
    @EnumSource(value = RequestStatus.class, names = {"ACCEPTED", "REJECTED", "CANCELLED"})
    void terminalStatesNeverMove(RequestStatus from) {
        for (RequestStatus to : RequestStatus.values()) assertThat(from.canTransitionTo(to)).isFalse();
    }
}