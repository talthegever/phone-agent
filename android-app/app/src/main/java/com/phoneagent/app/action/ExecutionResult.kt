package com.phoneagent.app.action

import com.phoneagent.app.resolver.ResolvedContact

sealed class ExecutionResult(val message: String) {
    class Success(message: String) : ExecutionResult(message)
    class Failure(message: String) : ExecutionResult(message)

    /** Nothing done yet: more than one contact fits, and the user picks which to call. */
    class Choose(message: String, val contacts: List<ResolvedContact>) : ExecutionResult(message)
}
