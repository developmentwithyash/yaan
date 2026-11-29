package com.yaan.core.common.result

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DomainResultTest {

    @Test
    fun testDomainResultFunctionalTransformations() {
        val success: DomainResult<Int> = DomainResult.Success(21)
        val mapped = success
            .map { it * 2 }
            .flatMap { DomainResult.Success("ans=$it") }

        var callbackValue: String? = null
        val folded = mapped
            .onSuccess { callbackValue = it }
            .onFailure { throw AssertionError("Should not invoke onFailure") }
            .fold(onSuccess = { it }, onFailure = { "err" })

        assertEquals("ans=42", folded)
        assertEquals("ans=42", callbackValue)
        assertEquals("ans=42", mapped.getOrNull())
    }

    @Test
    fun testDomainResultFailureVariantsAndBridging() {
        val networkErr: DomainResult<String> = DomainResult.Failure.Network("timeout", statusCode = 504)
        val storageErr: DomainResult<String> = DomainResult.Failure.Storage("disk-full")
        val validationErr: DomainResult<String> = DomainResult.Failure.Validation("email", "invalid")

        var capturedFailure: DomainResult.Failure? = null
        val transformed = networkErr
            .map { it.length }
            .onSuccess { throw AssertionError("Should not invoke onSuccess") }
            .onFailure { capturedFailure = it }

        assertNull(transformed.getOrNull())
        assertTrue(capturedFailure is DomainResult.Failure.Network)

        val yaanNet = networkErr.toYaanResult()
        assertTrue(yaanNet is YaanResult.Failure && yaanNet.error is YaanError.NetworkError)
        val roundTrip = yaanNet.toDomainResult()
        assertEquals(networkErr, roundTrip)

        val yaanStorage = storageErr.toYaanResult()
        assertTrue(yaanStorage is YaanResult.Failure && yaanStorage.error is YaanError.StorageError)

        val yaanVal = validationErr.toYaanResult()
        assertTrue(yaanVal is YaanResult.Failure && yaanVal.error is YaanError.ValidationError)
    }
}
