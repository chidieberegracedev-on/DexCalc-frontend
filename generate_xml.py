import sys

strings_file = "extract_strings.txt"
with open(strings_file, "r") as f:
    lines = f.readlines()

print("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>")
for line in lines:
    line = line.strip()
    if not line: continue
    key, val = line.split("=", 1)
    # escape for XML
    val = val.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("'", "\\'").replace('"', '\\"')
    print(f'    <string name="{key}">{val}</string>')
print("</resources>")
