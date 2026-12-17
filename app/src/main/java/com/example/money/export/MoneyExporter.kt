package com.example.money.export

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.example.money.data.db.MoneyAccountEntity
import com.example.money.data.db.MoneyCategoryEntity
import com.example.money.data.db.MoneyTransactionEntity
import com.example.money.domain.MoneyCurrencies
import com.example.money.domain.MoneyDate
import com.example.money.domain.MoneyMath
import com.example.money.domain.MoneyReportSummary
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.math.RoundingMode

object MoneyExporter {
    private const val EXPORT_DIR = "money_exports"

    /**
     * Pure deterministic CSV serializer used by both Android FileProvider export and unit tests.
     */
    fun buildTransactionsCsv(
        currencyCode: String,
        transactions: List<MoneyTransactionEntity>,
        accounts: List<MoneyAccountEntity>,
        categories: List<MoneyCategoryEntity>
    ): String {
        val accountMap = accounts.associateBy { it.id }
        val categoryMap = categories.associateBy { it.id }
        val sb = StringBuilder()
        sb.append("Date,Type,Category,Account,Amount,Currency,Note\n")
        val sorted = transactions.sortedWith(
            compareByDescending<MoneyTransactionEntity> { it.occurredOn }
                .thenByDescending { it.createdAt }
                .thenByDescending { it.id }
        )
        for (tx in sorted) {
            val amount = MoneyMath.centsToBigDecimal(tx.amountCents).setScale(2, RoundingMode.HALF_UP)
            val signedAmount = if (tx.kind == "expense") "-$amount" else amount.toPlainString()
            val catName = categoryMap[tx.categoryId]?.name ?: "Other"
            val accName = accountMap[tx.accountId]?.name ?: "Account"
            val typeLabel = if (tx.kind == "income") "Income" else "Expense"
            sb.append(escapeCsv(tx.occurredOn)).append(',')
                .append(escapeCsv(typeLabel)).append(',')
                .append(escapeCsv(catName)).append(',')
                .append(escapeCsv(accName)).append(',')
                .append(escapeCsv(signedAmount)).append(',')
                .append(escapeCsv(currencyCode)).append(',')
                .append(escapeCsv(tx.note))
                .append('\n')
        }
        return sb.toString()
    }

    fun buildPlainTextSummary(
        currencyCode: String,
        periodLabel: String,
        report: MoneyReportSummary
    ): String {
        return buildString {
            appendLine("DexCalc Money Manager — $periodLabel Report")
            appendLine("Net: ${MoneyCurrencies.format(report.net, currencyCode, 2)}")
            appendLine("Income: ${MoneyCurrencies.format(report.income, currencyCode, 2)}")
            appendLine("Spent: ${MoneyCurrencies.format(report.spent, currencyCode, 2)}")
            if (report.categoryBreakdown.isNotEmpty()) {
                appendLine()
                appendLine("By category:")
                report.categoryBreakdown.take(6).forEach { cat ->
                    appendLine("- ${cat.categoryName}: ${MoneyCurrencies.format(cat.amount, currencyCode, 2)} (${cat.percent}%)")
                }
            }
        }.trim()
    }

    fun writeCsvFile(
        context: Context,
        fileNamePrefix: String,
        currencyCode: String,
        transactions: List<MoneyTransactionEntity>,
        accounts: List<MoneyAccountEntity>,
        categories: List<MoneyCategoryEntity>
    ): File {
        val dir = ensureExportDir(context)
        val file = File(dir, "${fileNamePrefix}_${MoneyDate.todayIso()}.csv")
        val csv = buildTransactionsCsv(currencyCode, transactions, accounts, categories)
        file.writeText(csv, Charsets.UTF_8)
        return file
    }

    fun writePdfReportFile(
        context: Context,
        fileNamePrefix: String,
        currencyCode: String,
        periodLabel: String,
        report: MoneyReportSummary,
        accounts: List<MoneyAccountEntity>,
        categories: List<MoneyCategoryEntity>
    ): File {
        val dir = ensureExportDir(context)
        val file = File(dir, "${fileNamePrefix}_${MoneyDate.todayIso()}.pdf")
        val pdf = PdfDocument()

        val pageWidth = 595
        val pageHeight = 842
        val margin = 40f

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(17, 17, 19)
            textSize = 20f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(110, 110, 115)
            textSize = 11f
        }
        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(17, 17, 19)
            textSize = 13f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(34, 34, 38)
            textSize = 10.5f
        }
        val greenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 169, 88)
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val dividerPaint = Paint().apply {
            color = Color.rgb(220, 220, 224)
            strokeWidth = 1f
        }

        val accountMap = accounts.associateBy { it.id }
        val categoryMap = categories.associateBy { it.id }

        var pageNum = 1
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
        var canvas = page.canvas
        var y = 52f

        fun newPage() {
            pdf.finishPage(page)
            pageNum++
            page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
            canvas = page.canvas
            y = 52f
        }

        canvas.drawText("DexCalc Money Manager", margin, y, titlePaint)
        y += 18f
        canvas.drawText("$periodLabel Financial Report · Generated ${MoneyDate.todayIso()}", margin, y, subtitlePaint)
        y += 24f

        canvas.drawText("Summary", margin, y, sectionPaint)
        y += 16f
        canvas.drawText("Net: ${MoneyCurrencies.format(report.net, currencyCode, 2)}", margin, y, bodyPaint)
        canvas.drawText("Income: ${MoneyCurrencies.format(report.income, currencyCode, 2)}", margin + 175f, y, greenPaint)
        canvas.drawText("Spent: ${MoneyCurrencies.format(report.spent, currencyCode, 2)}", margin + 350f, y, bodyPaint)
        y += 16f
        canvas.drawLine(margin, y, pageWidth - margin, y, dividerPaint)
        y += 20f

        if (report.categoryBreakdown.isNotEmpty()) {
            canvas.drawText("Spending by Category", margin, y, sectionPaint)
            y += 16f
            for (cat in report.categoryBreakdown) {
                if (y > pageHeight - 60f) newPage()
                canvas.drawText(cat.categoryName, margin, y, bodyPaint)
                val amtStr = "${MoneyCurrencies.format(cat.amount, currencyCode, 2)} (${cat.percent}%)"
                canvas.drawText(amtStr, pageWidth - margin - bodyPaint.measureText(amtStr), y, bodyPaint)
                y += 15f
            }
            y += 10f
            canvas.drawLine(margin, y, pageWidth - margin, y, dividerPaint)
            y += 20f
        }

        canvas.drawText("Transactions (${report.periodTransactions.size})", margin, y, sectionPaint)
        y += 16f
        if (report.periodTransactions.isEmpty()) {
            canvas.drawText("No transactions recorded in this period.", margin, y, subtitlePaint)
        } else {
            for (tx in report.periodTransactions) {
                if (y > pageHeight - 50f) newPage()
                val catName = categoryMap[tx.categoryId]?.name ?: "Other"
                val accName = accountMap[tx.accountId]?.name ?: "Account"
                val amt = MoneyMath.centsToBigDecimal(tx.amountCents)
                val sign = if (tx.kind == "income") "+" else "-"
                val lineLeft = "${tx.occurredOn} · $catName ($accName)" +
                    if (tx.note.isNotBlank()) " — ${tx.note.take(28)}" else ""
                val amtText = "$sign${MoneyCurrencies.format(amt, currencyCode, 2, includeNegativeSign = false)}"
                canvas.drawText(lineLeft, margin, y, bodyPaint)
                val paintToUse = if (tx.kind == "income") greenPaint else bodyPaint
                canvas.drawText(amtText, pageWidth - margin - paintToUse.measureText(amtText), y, paintToUse)
                y += 15f
            }
        }

        pdf.finishPage(page)
        FileOutputStream(file).use { out -> pdf.writeTo(out) }
        pdf.close()
        return file
    }

    fun shareExportedFile(
        context: Context,
        file: File,
        mimeType: String,
        chooserTitle: String
    ) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.nameWithoutExtension)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun shareReportText(context: Context, title: String, text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(intent, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    private fun ensureExportDir(context: Context): File {
        val dir = File(context.cacheDir, EXPORT_DIR)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun escapeCsv(raw: String): String {
        val needsQuotes = raw.contains(',') || raw.contains('"') || raw.contains('\n') || raw.contains('\r')
        if (!needsQuotes) return raw
        return "\"" + raw.replace("\"", "\"\"") + "\""
    }
}
