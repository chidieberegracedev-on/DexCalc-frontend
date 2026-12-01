package com.example.data

data class LearnArticle(
    val id: String,
    val title: String,
    val category: String, // "Taxes", "Business Finance", "Investing", "Salary", "Loans", "Profit", "Cash Flow"
    val readTimeMinutes: Int,
    val summary: String,
    val fullContent: String
)

object LearnRepository {

    val categories = listOf(
        "All",
        "Taxes",
        "Business Finance",
        "Investing",
        "Salary",
        "Loans",
        "Profit",
        "Cash Flow"
    )

    val articles = listOf(
        LearnArticle(
            id = "1",
            title = "Understanding Progressive Tax Brackets",
            category = "Taxes",
            readTimeMinutes = 3,
            summary = "Why entering a higher tax bracket doesn't mean you make less money overall.",
            fullContent = """
                Many taxpayers fear moving into a higher tax bracket because they believe all their income will be taxed at the higher percentage. This is a common misconception!
                
                How Marginal Tax Rates Work:
                In a progressive tax system (such as in the US, UK, Canada, Australia, and Nigeria), your income is divided into slabs or 'brackets'. Each bracket is taxed only at its assigned rate.
                
                Example:
                If Bracket 1 is 10% up to $10,000 and Bracket 2 is 20% for income above $10,000:
                If you earn $12,000:
                • Your first $10,000 is taxed at 10% = $1,000
                • Only the remaining $2,000 is taxed at 20% = $400
                • Total Tax = $1,400 (Effective rate: 11.6%)
                
                Key Takeaway:
                Earning more income will virtually always increase your net take-home pay, even if it pushes a portion of your earnings into a higher marginal bracket!
            """.trimIndent()
        ),
        LearnArticle(
            id = "2",
            title = "Tax Deductions & Relief Allowances Explained",
            category = "Taxes",
            readTimeMinutes = 4,
            summary = "How pre-tax deductions lower your taxable income base and save you money.",
            fullContent = """
                Tax deductions reduce your gross income before tax brackets are calculated.
                
                Standard vs Itemized Deductions:
                • Standard Deduction: A fixed dollar reduction provided automatically by law.
                • Itemized / Relief Allowances: Specific expenses (e.g. pension contributions, healthcare, interest) that lower your taxable base.
                
                Pro Tip:
                Always log your eligible business expenses or pension contributions into DexCalc's Tax Calculator to view immediate net savings!
            """.trimIndent()
        ),
        LearnArticle(
            id = "3",
            title = "Mastering Profit Margins vs. Markups",
            category = "Business Finance",
            readTimeMinutes = 3,
            summary = "Avoid the critical pricing error that causes small retail businesses to lose money.",
            fullContent = """
                Confusing Margin with Markup is one of the top reasons small businesses misprice inventory and run into cash flow deficits.
                
                Definitions:
                • Cost of Goods Sold (COGS): What you paid to acquire or manufacture the item.
                • Revenue: What the customer pays you.
                
                Formulas:
                • Profit Margin = (Revenue - Cost) ÷ Revenue × 100
                • Markup = (Revenue - Cost) ÷ Cost × 100
                
                Real Example:
                If an item costs $50 and you sell it for $100:
                • Your Profit is $50
                • Your Markup is 100% ($50 ÷ $50)
                • Your Profit Margin is 50% ($50 ÷ $100)
            """.trimIndent()
        ),
        LearnArticle(
            id = "4",
            title = "Managing Business Cash Flow Deficits",
            category = "Business Finance",
            readTimeMinutes = 3,
            summary = "Why profitable companies still go bankrupt due to cash timing mismatches.",
            fullContent = """
                A business can be profitable on paper while still running out of cash to pay staff, rent, or suppliers.
                
                Working Capital Timing:
                If you deliver goods today but customers pay in 60 days, you must fund operations during those 60 days.
                
                3 Steps to Improve Cash Flow:
                1. Invoice immediately upon job completion.
                2. Offer small discounts (e.g., 2% off) for 10-day early payments.
                3. Maintain a 3-month operating reserve in liquid business savings.
            """.trimIndent()
        ),
        LearnArticle(
            id = "5",
            title = "The Magic of Compound Interest",
            category = "Investing",
            readTimeMinutes = 4,
            summary = "How small recurring contributions snowball into exponential wealth over 10+ years.",
            fullContent = """
                Albert Einstein allegedly called compound interest the 'eighth wonder of the world'. Unlike simple interest, compound interest pays you interest on your accumulated interest!
                
                The 3 Engines of Compounding:
                1. Time: Starting 5 years earlier can double your eventual portfolio payout.
                2. Consistency: Regular monthly contributions build momentum faster than lump sums.
                3. Reinvestment: Never withdraw dividend or interest payouts if long-term growth is your primary objective.
                
                Rule of 72 Shortcut:
                To estimate how many years it takes for your money to double, divide 72 by your annual interest rate.
                • At 8% interest: 72 ÷ 8 = 9 years to double your portfolio!
            """.trimIndent()
        ),
        LearnArticle(
            id = "6",
            title = "Evaluating Return on Investment (ROI)",
            category = "Investing",
            readTimeMinutes = 3,
            summary = "How to compare real estate, stocks, and business capital projects objectively.",
            fullContent = """
                Return on Investment (ROI) evaluates the efficiency of capital allocated across different asset classes.
                
                Simple ROI vs. CAGR:
                • Simple ROI measures raw percentage gain regardless of time.
                • CAGR (Compound Annual Growth Rate) standardizes returns on a per-year basis so you can compare a 2-year trade with a 10-year property holding.
            """.trimIndent()
        ),
        LearnArticle(
            id = "7",
            title = "Gross Salary vs. Net Take-Home Pay",
            category = "Salary",
            readTimeMinutes = 2,
            summary = "A quick guide to payroll deductions including pension, health, and income tax.",
            fullContent = """
                When evaluating a new job offer or pay rise, the advertised 'Gross Salary' is never the amount deposited into your bank account.
                
                Common Payroll Deductions:
                • Income Tax: Computed progressively based on local tax authority brackets.
                • Statutory Pension: Employees often contribute 5%–10% of gross pay directly to approved retirement funds.
                • Health Insurance / Benefits: Pre-tax deductions for medical coverage.
            """.trimIndent()
        ),
        LearnArticle(
            id = "8",
            title = "Amortization & Interest on Business Loans",
            category = "Loans",
            readTimeMinutes = 3,
            summary = "Understand how early loan payments go primarily toward interest rather than principal.",
            fullContent = """
                In an amortized business loan, monthly payments remain constant, but the proportion going toward principal increases over time.
                
                Early Payment Reality:
                In year 1, up to 70% of your monthly payment covers interest charges. By year 5, the majority reduces principal debt.
                
                Pro Tip:
                Making extra principal-only payments early in the loan term drastically reduces total interest paid.
            """.trimIndent()
        ),
        LearnArticle(
            id = "9",
            title = "Break-Even Analysis for Small Businesses",
            category = "Profit",
            readTimeMinutes = 3,
            summary = "How many units or sales dollars do you need to stop losing money?",
            fullContent = """
                Your break-even point is the exact sales volume where total revenue equals total costs (fixed + variable).
                
                Why It Matters:
                Knowing your break-even sales volume tells you if a business idea or new product line is realistic before spending capital on inventory.
            """.trimIndent()
        ),
        LearnArticle(
            id = "10",
            title = "How Discounting Drives Sales Velocity & Cash Flow",
            category = "Cash Flow",
            readTimeMinutes = 3,
            summary = "Using tactical promotional discounts to clear dead stock and inject quick cash.",
            fullContent = """
                Holding slow-moving inventory ties up cash that could be reinvested into high-margin stock.
                
                Tactical Discounting:
                Discounting aged inventory by 20%–30% recovers working capital quickly, eliminating storage holding costs.
            """.trimIndent()
        ),
        LearnArticle(
            id = "11",
            title = "Demystifying Mortgage Payments: Understanding PITI",
            category = "Loans",
            readTimeMinutes = 4,
            summary = "How Principal, Interest, Property Taxes, Insurance, and PMI make up your true monthly housing cost.",
            fullContent = """
                When purchasing a home, your monthly housing payment is usually composed of four key pillars known as PITI:
                
                1. Principal (P): The portion that pays down your original loan balance and builds home equity.
                2. Interest (I): The fee charged by the lender based on your APR. Early years in an amortization schedule consist mostly of interest.
                3. Taxes (T): Annual municipal property taxes collected by your lender in an escrow account.
                4. Insurance (I): Homeowners insurance policy premiums plus Private Mortgage Insurance (PMI) if your down payment is below 20%.
                
                The 20% Down Payment Advantage:
                Putting 20% down avoids PMI fees (saving 0.5%–1.5% of your loan annually) and secures lower borrowing rates.
            """.trimIndent()
        )
    )

    fun searchArticles(query: String): List<LearnArticle> {
        if (query.isBlank()) return articles
        val q = query.lowercase().trim()
        return articles.filter {
            it.title.lowercase().contains(q) ||
                    it.category.lowercase().contains(q) ||
                    it.summary.lowercase().contains(q)
        }
    }
}
