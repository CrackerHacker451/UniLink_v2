package com.example.unilink.models

data class AiCopilotResponse(
    var query: String = "",
    var answerText: String = "",
    var codeSnippet: String? = null,
    var suggestedAction: String? = null,
    var verifiableComputeTx: String? = null
)
