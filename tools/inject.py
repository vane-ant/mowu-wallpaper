import os
P = os.path.dirname(os.path.abspath(__file__)) + '/..'
src = open(os.path.join(P, 'orig', 'hoshi.html'), encoding='utf-8').read()
adapter = open(os.path.join(P, 'tools', 'adapter.js'), encoding='utf-8').read()
assert src.count('</body>') == 1
out = src.replace('</body>', '<script>\n' + adapter + '\n</script>\n</body>')
open(os.path.join(P, 'assets', 'hoshi.html'), 'w', encoding='utf-8').write(out)
print('injected', len(out))
