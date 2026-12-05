package com.wolfberserkr.huginn.core.data

/** Any backend failure that is neither an auth nor a connectivity problem. [status] is the HTTP status when known. */
class HuginnApiException(message: String, cause: Throwable? = null, val status: Int? = null) : Exception(message, cause)

/** The session is missing, expired or rejected: the user must sign in again. */
class HuginnAuthException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** The backend could not be reached (no network, timeout). Retrying later may work. */
class HuginnOfflineException(message: String, cause: Throwable? = null) : Exception(message, cause)
