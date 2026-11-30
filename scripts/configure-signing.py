#!/usr/bin/env python3
"""Generate a persistent release key and configure GitHub secrets without printing them."""
import argparse
import base64
import json
import os
from pathlib import Path
import secrets
import subprocess

parser = argparse.ArgumentParser()
parser.add_argument('--repo', default='ashpex/owlcloud')
parser.add_argument('--generate-only', action='store_true')
args = parser.parse_args()
root = Path(__file__).resolve().parents[1]
private = root / '.signing'
private.mkdir(mode=0o700, exist_ok=True)
private.chmod(0o700)
key = private / 'owlcloud-release.jks'
credentials = private / 'credentials.json'
if key.exists() != credentials.exists():
    raise SystemExit('Incomplete signing material; preserve it and recover the matching key/password before continuing.')
if not key.exists():
    password = secrets.token_urlsafe(48)
    config = {'alias': 'owlcloud', 'store_password': password, 'key_password': password}
    # Persist credentials before key generation, so interruption cannot lose the password.
    fd = os.open(credentials, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
    with os.fdopen(fd, 'w') as stream:
        json.dump(config, stream)
    env = dict(os.environ, OWLCLOUD_KEY_PASSWORD=password)
    subprocess.run(['keytool', '-genkeypair', '-keystore', str(key), '-storetype', 'JKS',
                    '-storepass:env', 'OWLCLOUD_KEY_PASSWORD', '-keypass:env', 'OWLCLOUD_KEY_PASSWORD',
                    '-alias', config['alias'], '-keyalg', 'RSA', '-keysize', '4096', '-validity', '10000',
                    '-dname', 'CN=Owlcloud, OU=Android, O=Ashpex', '-noprompt'], env=env, check=True,
                   stdout=subprocess.DEVNULL, stderr=subprocess.PIPE)
key.chmod(0o600)
credentials.chmod(0o600)
config = json.loads(credentials.read_text())
subprocess.run(['keytool', '-list', '-keystore', str(key), '-storepass:env', 'OWLCLOUD_KEY_PASSWORD',
                '-alias', config['alias']], env=dict(os.environ, OWLCLOUD_KEY_PASSWORD=config['store_password']),
               check=True, stdout=subprocess.DEVNULL, stderr=subprocess.PIPE)
print('Release signing key is ready in .signing/ (excluded from Git). Back up this directory securely.')
if args.generate_only:
    raise SystemExit(0)
env = dict(os.environ, GH_HOST='github.com')
# Verify the account before transmitting any signing material.
try:
    login = subprocess.check_output(['gh', 'api', 'user', '--jq', '.login'], env=env, text=True).strip()
except subprocess.CalledProcessError:
    raise SystemExit('GitHub account verification failed. No secrets were uploaded; rerun when gh can reach GitHub.')
if login.lower() != 'ashpex':
    raise SystemExit('Expected gh account ashpex; select it with gh auth switch --hostname github.com --user ashpex.')
subprocess.run(['gh', 'repo', 'view', args.repo, '--json', 'nameWithOwner'], env=env, check=True,
               stdout=subprocess.DEVNULL)
values = {
    'ANDROID_KEYSTORE_BASE64': base64.b64encode(key.read_bytes()).decode(),
    'ANDROID_KEYSTORE_PASSWORD': config['store_password'],
    'ANDROID_KEY_ALIAS': config['alias'],
    'ANDROID_KEY_PASSWORD': config['key_password'],
}
for name, value in values.items():
    subprocess.run(['gh', 'secret', 'set', name, '--repo', args.repo], input=value,
                   text=True, env=env, check=True)
    print(f'Configured {name}')
