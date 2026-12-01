package com.example.data.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SavedCalculationDaoTest {

    private lateinit var db: DexCalcDatabase
    private lateinit var dao: SavedCalculationDao
    private lateinit var historyDao: CalculationHistoryDao

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, DexCalcDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.savedCalculationDao()
        historyDao = db.historyDao()
    }

    @After
    fun closeDb() {
        db.close()
    }

    @Test
    fun testInsertAndRetrieveSavedCalculation() = runBlocking {
        val item = SavedCalculation(
            title = "Mortgage — New Home",
            calculatorId = "MORTGAGE",
            calculatorTitle = "Mortgage Calculator",
            inputState = "MORTGAGE|homePrice=350000|downPayment=70000|rate=6.5|term=30",
            inputsSummary = "$350,000 • 20% down • 6.5% • 30 yr",
            resultState = "$1,769.77/mo",
            resultSummary = "Monthly Payment: $1,769.77",
            currencyContext = "USD"
        )

        val id = dao.insert(item)
        assertTrue(id > 0)

        val retrieved = dao.getById(id)
        assertNotNull(retrieved)
        assertEquals("Mortgage — New Home", retrieved?.title)
        assertEquals("MORTGAGE", retrieved?.calculatorId)
        assertEquals("$1,769.77/mo", retrieved?.resultState)
    }

    @Test
    fun testRenameSavedCalculation() = runBlocking {
        val item = SavedCalculation(
            title = "2027 Tax Estimate",
            calculatorId = "TAX",
            calculatorTitle = "Tax Calculator",
            inputState = "TAX|country=United States|gross=85000",
            inputsSummary = "Gross: $85,000",
            resultState = "$11,240",
            resultSummary = "Estimated Tax: $11,240",
            currencyContext = "USD"
        )
        val id = dao.insert(item)

        dao.rename(id, "2027 Tax Plan Final")

        val retrieved = dao.getById(id)
        assertEquals("2027 Tax Plan Final", retrieved?.title)
    }

    @Test
    fun testDuplicateSavedCalculation() = runBlocking {
        val original = SavedCalculation(
            title = "Tech Salary Calculation",
            calculatorId = "SALARY",
            calculatorTitle = "Salary Calculator",
            inputState = "SALARY|gross=120000|freq=ANNUAL",
            inputsSummary = "$120,000 / year",
            resultState = "$7,450/mo net",
            resultSummary = "Net Monthly: $7,450",
            currencyContext = "USD"
        )
        val originalId = dao.insert(original)
        val fetched = dao.getById(originalId)!!

        val duplicate = fetched.copy(
            id = 0,
            title = "${fetched.title} Copy",
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )
        val dupId = dao.insert(duplicate)

        assertNotEquals(originalId, dupId)
        val dupFetched = dao.getById(dupId)
        assertNotNull(dupFetched)
        assertEquals("Tech Salary Calculation Copy", dupFetched?.title)
        assertEquals("SALARY", dupFetched?.calculatorId)
    }

    @Test
    fun testDeleteSavedCalculation() = runBlocking {
        val item = SavedCalculation(
            title = "Temporary Calculation",
            calculatorId = "DISCOUNT",
            calculatorTitle = "Discount Calculator",
            inputState = "DISCOUNT|original=100|discount=20",
            inputsSummary = "$100 with 20% off",
            resultState = "$80",
            resultSummary = "Final Price: $80",
            currencyContext = "USD"
        )
        val id = dao.insert(item)
        assertNotNull(dao.getById(id))

        dao.deleteById(id)
        assertNull(dao.getById(id))
    }

    @Test
    fun testSearchSavedCalculations() = runBlocking {
        dao.insert(SavedCalculation(title = "Emergency Fund Target", calculatorId = "COMPOUND", calculatorTitle = "Compound Interest", inputState = "", inputsSummary = "", resultState = "$10,000", resultSummary = ""))
        dao.insert(SavedCalculation(title = "Car Loan Plan", calculatorId = "LOAN", calculatorTitle = "Business Loan", inputState = "", inputsSummary = "", resultState = "$450/mo", resultSummary = ""))

        val results = dao.searchSaved("Emergency").first()
        assertEquals(1, results.size)
        assertEquals("Emergency Fund Target", results.first().title)
    }

    @Test
    fun testHistoryAndSavedCalculationsSeparation() = runBlocking {
        // Unsaves/Calculated items remain in History
        val historyItem = CalculationHistory(
            calculatorType = "COMPOUND",
            calculatorTitle = "Compound Interest Calculator",
            inputsJson = "P: $10,000",
            resultSummary = "$15,000",
            resultJson = "$15,000"
        )
        val historyId = historyDao.insert(historyItem)
        assertTrue(historyId > 0)

        // SavedCalculations table is still empty until explicit Save action
        val savedListBefore = dao.getAllSaved().first()
        assertEquals(0, savedListBefore.size)

        // Explicit Save action inserts into SavedCalculation
        val savedItem = SavedCalculation(
            title = "Compound Interest Plan",
            calculatorId = "COMPOUND",
            calculatorTitle = "Compound Interest Calculator",
            inputState = "COMPOUND|p=10000.0|r=8.5|y=10|m=300.0|freq=12",
            inputsSummary = "P: $10,000 • 10 yrs @ 8.5%",
            resultState = "$22,500.00",
            resultSummary = "Total: $22,500.00",
            currencyContext = "$"
        )
        val savedId = dao.insert(savedItem)
        assertTrue(savedId > 0)

        val savedListAfter = dao.getAllSaved().first()
        assertEquals(1, savedListAfter.size)
        assertEquals("Compound Interest Plan", savedListAfter.first().title)
    }

    @Test
    fun testCompoundInterestStateRestoration() = runBlocking {
        val compoundSave = SavedCalculation(
            title = "Retirement Compound Interest",
            calculatorId = "COMPOUND",
            calculatorTitle = "Compound Interest Calculator",
            inputState = "COMPOUND|p=25000.0|r=7.5|y=15|m=500.0|freq=12",
            inputsSummary = "P: $25,000 • 15 yrs @ 7.5% • $500/mo",
            resultState = "$180,450.12",
            resultSummary = "Total Value: $180,450.12",
            currencyContext = "$"
        )
        val id = dao.insert(compoundSave)
        val retrieved = dao.getById(id)!!

        val params = retrieved.inputState.split("|")
            .filter { it.contains("=") }
            .associate {
                val idx = it.indexOf("=")
                it.substring(0, idx) to it.substring(idx + 1)
            }

        assertEquals("25000.0", params["p"])
        assertEquals("7.5", params["r"])
        assertEquals("15", params["y"])
        assertEquals("500.0", params["m"])
        assertEquals("12", params["freq"])
    }
}
