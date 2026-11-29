package com.yaan.core.common.result

/**
 * Structured domain result hierarchy with network, storage, and validation error variants (Issue #91).
 */
sealed interface DomainResult<out T> {
    data class Success<out T>(val data: T) : DomainResult<T>

    sealed interface Failure : DomainResult<Nothing> {
        val message: String

        data class Network(
            override val message: String,
            val statusCode: Int? = null,
            val cause: Throwable? = null
        ) : Failure

        data class Storage(
            override val message: String,
            val cause: Throwable? = null
        ) : Failure

        data class Validation(
            val field: String,
            override val message: String
        ) : Failure

        data class Unknown(
            override val message: String,
            val cause: Throwable? = null
        ) : Failure
    }
}

fun <T> DomainResult<T>.getOrNull(): T? = when (this) {
    is DomainResult.Success -> data
    is DomainResult.Failure -> null
}

inline fun <T, R> DomainResult<T>.map(transform: (T) -> R): DomainResult<R> = when (this) {
    is DomainResult.Success -> DomainResult.Success(transform(data))
    is DomainResult.Failure -> this
}

inline fun <T, R> DomainResult<T>.flatMap(transform: (T) -> DomainResult<R>): DomainResult<R> = when (this) {
    is DomainResult.Success -> transform(data)
    is DomainResult.Failure -> this
}

inline fun <T> DomainResult<T>.onSuccess(action: (T) -> Unit): DomainResult<T> {
    if (this is DomainResult.Success) action(data)
    return this
}

inline fun <T> DomainResult<T>.onFailure(action: (DomainResult.Failure) -> Unit): DomainResult<T> {
    if (this is DomainResult.Failure) action(this)
    return this
}

inline fun <T, R> DomainResult<T>.fold(
    onSuccess: (T) -> R,
    onFailure: (DomainResult.Failure) -> R
): R = when (this) {
    is DomainResult.Success -> onSuccess(data)
    is DomainResult.Failure -> onFailure(this)
}

fun <T> DomainResult<T>.toYaanResult(): YaanResult<T> = when (this) {
    is DomainResult.Success -> YaanResult.Success(data)
    is DomainResult.Failure.Network -> YaanResult.Failure(YaanError.NetworkError(message, statusCode))
    is DomainResult.Failure.Storage -> YaanResult.Failure(YaanError.StorageError(message, cause))
    is DomainResult.Failure.Validation -> YaanResult.Failure(YaanError.ValidationError(field, message))
    is DomainResult.Failure.Unknown -> YaanResult.Failure(YaanError.UnknownError(message, cause))
}

fun <T> YaanResult<T>.toDomainResult(): DomainResult<T> = when (this) {
    is YaanResult.Success -> DomainResult.Success(data)
    is YaanResult.Failure -> when (val e = error) {
        is YaanError.NetworkError -> DomainResult.Failure.Network(e.message, e.statusCode)
        is YaanError.StorageError -> DomainResult.Failure.Storage(e.message, e.cause)
        is YaanError.ValidationError -> DomainResult.Failure.Validation(e.field, e.message)
        else -> DomainResult.Failure.Unknown(e.message)
    }
}
