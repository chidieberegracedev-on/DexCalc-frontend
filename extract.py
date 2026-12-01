import os
import re

engines_dir = "app/src/main/java/com/example/engine"
data_dirs = ["app/src/main/java/com/example/data/currency", "app/src/main/java/com/example/data/tax", "app/src/main/java/com/example/data/help", "app/src/main/java/com/example/data"]
ui_dir = "app/src/main/java/com/example/ui/screens/calculators"

files_to_check = []
for d in [engines_dir] + data_dirs + [ui_dir]:
    for root, _, files in os.walk(d):
        for f in files:
            if f.endswith(".kt"):
                files_to_check.append(os.path.join(root, f))

strings = set()
for f in files_to_check:
    with open(f, 'r') as file:
        content = file.read()
        for m in re.finditer(r'primaryLabel\s*=\s*"([^"]+)"', content): strings.add(m.group(1))
        for m in re.finditer(r'title\s*=\s*"([^"]+)"', content): strings.add(m.group(1))
        for m in re.finditer(r'SupportingMetric\s*\(\s*"([^"]+)"', content): strings.add(m.group(1))
        for m in re.finditer(r'label\s*=\s*"?([^"\$\n]+)"', content): strings.add(m.group(1))
        for m in re.finditer(r'fieldLabel\s*=\s*"([^"\$\n]+)"', content): strings.add(m.group(1))
        if "LearnRepository.kt" in f:
            for m in re.finditer(r'category\s*=\s*"([^"]+)"', content): strings.add(m.group(1))
            for m in re.finditer(r'"(Taxes|Business Finance|Investing|Salary|Loans|Profit|Cash Flow|All)"', content): strings.add(m.group(1))

strings.update(["Converted Value", "Amount to Convert", "Rates last updated", "OFFLINE OK", "Source Amount", "Exchange Rate", "Inverse Rate", "Last Cache Update", "Offline rate cache is active. Always confirm real-time settlement rates with your financial institution before executing large foreign transaction transfers.", "Taxes", "Business Finance", "Investing", "Salary"])

def to_key(s):
    res = s.lower()
    res = re.sub(r'[^a-z0-9]', '_', res)
    res = re.sub(r'_+', '_', res)
    res = res.strip('_')
    return "dyn_" + res

with open("extract_strings.txt", "w") as out:
    for s in sorted(strings):
        out.write(f"{to_key(s)}={s}\n")
