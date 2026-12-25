package com.serenity.vpn.vpn

import org.junit.Assert.assertEquals
import org.junit.Test

class CoreErrorTranslatorTest {
    @Test
    fun classifiesCommonCoreAndNetworkErrors() {
        assertEquals(
            DiagnosticErrorKind.DPI_CUT,
            CoreErrorTranslator.classify("read tcp: connection reset by peer").kind,
        )
        assertEquals(
            DiagnosticErrorKind.TLS_OR_CLOCK,
            CoreErrorTranslator.classify("x509: certificate has expired or is not yet valid").kind,
        )
        assertEquals(
            DiagnosticErrorKind.SUBSCRIPTION_403,
            CoreErrorTranslator.classify("HTTP 403 Forbidden").kind,
        )
        assertEquals(
            DiagnosticErrorKind.NO_NETWORK,
            CoreErrorTranslator.classify("dial tcp: network is unreachable").kind,
        )
    }
}
