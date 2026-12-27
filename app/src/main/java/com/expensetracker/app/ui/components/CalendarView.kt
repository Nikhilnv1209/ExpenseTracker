package com.expensetracker.app.ui.components

data class DailyExpense(
    val day: Int,
    val epochDay: Long,
    val total: Double,
    val income: Double = 0.0,
)
