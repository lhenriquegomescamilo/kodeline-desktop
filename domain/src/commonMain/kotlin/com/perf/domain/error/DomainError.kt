package com.perf.domain.error

// Root of every sealed error branch. Fallible functions return Either<a branch, A>; nothing in
// the domain throws or names Exception in a signature.
sealed interface DomainError {
    val message: String
}
