#!/usr/bin/env python3
"""Make the generated Android release build use the keystore given by env vars (PF_KEYSTORE_PATH, PF_KEYSTORE_PASSWORD, PF_KEY_ALIAS, PF_KEY_PASSWORD).
Fails loudly if the generated build.gradle does not have the expected shape, so we never silently ship a debug-signed APK."""
import re, sys
p = sys.argv[1]; s = open(p).read()
cfg = '''        release {
            storeFile file(System.getenv("PF_KEYSTORE_PATH"))
            storePassword System.getenv("PF_KEYSTORE_PASSWORD")
            keyAlias System.getenv("PF_KEY_ALIAS")
            keyPassword System.getenv("PF_KEY_PASSWORD")
        }
'''
m = re.search(r'signingConfigs\s*\{', s)
if not m: sys.exit('signingConfigs block not found')
s = s[:m.end()] + '\n' + cfg + s[m.end():]
# in buildTypes.release, use the release signing config instead of debug
bt = re.search(r'buildTypes\s*\{.*?release\s*\{(.*?)\n        \}', s, re.S)
if not bt: sys.exit('buildTypes.release not found')
body = bt.group(1)
if 'signingConfig signingConfigs.debug' not in body: sys.exit('release signingConfig line not found')
new = body.replace('signingConfig signingConfigs.debug', 'signingConfig signingConfigs.release')
s = s[:bt.start(1)] + new + s[bt.end(1):]
open(p, 'w').write(s); print('release signing wired')
