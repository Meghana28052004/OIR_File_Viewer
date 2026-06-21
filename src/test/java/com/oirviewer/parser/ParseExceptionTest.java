package com.oirviewer.parser;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class ParseExceptionTest {
    @Test
    void constructorsPreserveMessageAndCause() {
        ParseException messageOnly = new ParseException("bad");
        assertEquals("bad", messageOnly.getMessage());

        RuntimeException cause = new RuntimeException("cause");
        ParseException withCause = new ParseException("wrapped", cause);
        assertEquals("wrapped", withCause.getMessage());
        assertSame(cause, withCause.getCause());
    }
}
