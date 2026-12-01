package com.example.engine

data class SupportingMetric(
    val label: String,
    val value: String,
    val badge: String? = null
)

data class SmartResult(
    val calculatorType: String,
    val title: String,
    val primaryResult: String,
    val primaryLabel: String,
    val supportingMetrics: List<SupportingMetric> = emptyList(),
    val interpretation: String,
    val recommendation: String,
    val formula: String,
    val workedExample: String,
    val disclaimer: String? = null,
    val assumptions: List<String> = emptyList(),
    val methodology: String? = null
)
