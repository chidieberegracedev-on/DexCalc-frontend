import sys

translations = {
    "Converted Value": "转换结果",
    "Amount to Convert": "兑换金额",
    "Rates last updated": "汇率最后更新于",
    "OFFLINE OK": "离线可用",
    "Source Amount": "原始金额",
    "Exchange Rate": "汇率",
    "Inverse Rate": "反向汇率",
    "Last Cache Update": "最后缓存更新",
    "Offline rate cache is active. Always confirm real-time settlement rates with your financial institution before executing large foreign transaction transfers.": "离线汇率缓存已启用。在执行大额跨境转账前，请务必与您的金融机构确认实时结算汇率。",
    "Taxes": "税务",
    "Business Finance": "商业财务",
    "Investing": "投资",
    "Salary": "薪资",
    "Loans": "贷款",
    "Profit": "利润",
    "Cash Flow": "现金流",
    "All": "全部",
    "Estimated Tax Liability": "预计应纳税额",
    "Estimated Total Tax": "预计总税额",
    "Gross Income": "总收入",
    "Total Deductions": "总扣除额",
    "Taxable Base": "应税基数",
    "Net Take-Home": "净收入",
    "Effective Rate": "实际税率",
    "Monthly Payment": "月供",
    "Estimated Monthly Repayment": "预计每月还款",
    "Gross Profit Margin": "毛利率",
    "Estimated Future Portfolio Balance": "预计未来投资组合余额",
    "Break-even Volume": "盈亏平衡量",
    "Required Break-Even Sales Volume": "所需盈亏平衡销售量",
    "Estimated Net Monthly Take-Home": "预计每月净收入",
    "Final Price": "最终价格",
    "Final Discounted Price": "最终折扣价",
    "Return on Investment": "投资回报率",
    "Return on Investment (ROI)": "投资回报率 (ROI)",
    "Total Return on Investment": "总投资回报",
    "Monthly Payment (PITI)": "月供 (PITI)",
    "Total Monthly Housing Cost (PITI)": "每月总住房成本 (PITI)",
    "Property Taxes": "房产税",
    "Property Tax": "房产税",
    "Home Insurance (Annual)": "房屋保险（年度）",
    "HOA / Condo Fee (Monthly)": "物业费（每月）",
    "Annual Gross Income": "年总收入",
    "Monthly Gross": "月总收入",
    "Pension (%)": "养老金 (%)",
    "Monthly Pension ($pensionPercentage%)": "每月养老金 ($pensionPercentage%)",
    "Monthly Tax ($taxPercentage%)": "每月税务 ($taxPercentage%)",
    "Original List Price": "原标价",
    "Discount Rate (%)": "折扣率 (%)",
    "Loan Amount": "贷款金额",
    "Interest Rate (APR)": "利率 (APR)",
    "Loan Term (Years)": "贷款期限（年）",
    "Down Payment": "首付",
    "Home Purchase Price": "购房价格",
    "Total Savings": "总节省",
    "Discount & Savings": "折扣与节省",
    "Discount Applied": "已应用折扣",
    "Net Gain / Loss": "净收益/亏损",
    "Total Return Value": "总回报价值",
    "Initial Investment Outlay": "初始投资支出"
}

with open("extract_strings.txt", "r") as f:
    lines = f.readlines()

print("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>")
for line in lines:
    line = line.strip()
    if not line: continue
    key, val = line.split("=", 1)
    
    translated_val = translations.get(val, val)
    translated_val = translated_val.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("'", "\\'").replace('"', '\\"')
    print(f'    <string name="{key}">{translated_val}</string>')
print("</resources>")
