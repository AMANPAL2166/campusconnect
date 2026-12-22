package com.campusconnect.common.exception;

import org.junit.jupiter.api.Test;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.ProblemDetail;

import static org.assertj.core.api.Assertions.assertThat;

class QueryTimeoutHandlerTest {
    @Test
    void timeoutBecomes503WithAStableCode() {
        ProblemDetail pd = new GlobalExceptionHandler().handleQueryTimeout(new QueryTimeoutException("slow"));
        assertThat(pd.getStatus()).isEqualTo(503);
        assertThat(pd.getProperties().get("code")).isEqualTo("QUERY_TIMEOUT");
    }
}