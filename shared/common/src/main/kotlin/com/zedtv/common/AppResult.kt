package com.zedtv.common

sealed interface AppResult<out T> {
  data class Success<T>(val value: T) : AppResult<T>
  data class Failure(
    val message: String,
    val code: String = "UNKNOWN",
    val cause: Throwable? = null
  ) : AppResult<Nothing>
}

inline fun <T, R> AppResult<T>.map(transform: (T) -> R): AppResult<R> = when (this) {
  is AppResult.Success -> AppResult.Success(transform(value))
  is AppResult.Failure -> this
}

inline fun <T> AppResult<T>.onSuccess(block: (T) -> Unit): AppResult<T> {
  if (this is AppResult.Success) block(value)
  return this
}

inline fun <T> AppResult<T>.onFailure(block: (AppResult.Failure) -> Unit): AppResult<T> {
  if (this is AppResult.Failure) block(this)
  return this
}

fun <T> AppResult<T>.getOrNull(): T? = (this as? AppResult.Success)?.value
