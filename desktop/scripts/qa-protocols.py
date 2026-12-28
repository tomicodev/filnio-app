"""Run desktop suites with disposable loopback servers and isolated app state.
Requires asyncssh, pyftpdlib and pyopenssl in a QA virtual environment.
"""
import datetime as dt
import ipaddress
import json
import os
from pathlib import Path
import secrets
import socket
import subprocess
import sys
import tempfile
import time

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import rsa
from cryptography.x509.oid import NameOID

SCRIPTS = Path(__file__).resolve().parent
HOST = '127.0.0.1'


def make_cert(root):
    now = dt.datetime.now(dt.timezone.utc)
    key = rsa.generate_private_key(public_exponent=65537, key_size=2048)
    name = x509.Name([x509.NameAttribute(NameOID.COMMON_NAME, HOST)])
    cert = (x509.CertificateBuilder().subject_name(name).issuer_name(name)
            .public_key(key.public_key()).serial_number(x509.random_serial_number())
            .not_valid_before(now - dt.timedelta(minutes=1))
            .not_valid_after(now + dt.timedelta(hours=1))
            .add_extension(x509.SubjectAlternativeName([x509.IPAddress(ipaddress.ip_address(HOST))]), False)
            .sign(key, hashes.SHA256()))
    (root / 'cert.pem').write_bytes(cert.public_bytes(serialization.Encoding.PEM))
    (root / 'key.pem').write_bytes(key.private_bytes(serialization.Encoding.PEM,
        serialization.PrivateFormat.PKCS8, serialization.NoEncryption()))


def main(root, report):
    report.mkdir(parents=True, exist_ok=True)
    (root / 'Downloads').mkdir()
    make_cert(root)
    config = dict(host=HOST, username='fixture', password=secrets.token_urlsafe(32),
                  root=str(root / 'servers'), cert=str(root / 'cert.pem'), key=str(root / 'key.pem'))
    protocols = ['sftp', 'ftp', 'ftps']
    with socket.socket() as a, socket.socket() as b, socket.socket() as c:
        for name, sock in zip(protocols, (a, b, c)):
            sock.bind((HOST, 0))
            config[name] = sock.getsockname()[1]
    path = root / 'fixture.json'
    path.write_text(json.dumps(config), encoding='ascii')
    children = []
    try:
        for name in protocols:
            child = subprocess.Popen([sys.executable, str(SCRIPTS / 'protocol-fixtures.py'), str(path), name])
            children.append(child)
            for _ in range(200):
                if child.poll() is not None:
                    raise RuntimeError(name + ' fixture did not start')
                try:
                    with socket.create_connection((HOST, config[name]), timeout=.1):
                        break
                except OSError:
                    time.sleep(.05)
            else:
                raise TimeoutError(name)
        env = {k: v for k, v in os.environ.items() if not k.startswith('FILNIO_QA_')}
        env.update(HOME=str(root), USERPROFILE=str(root), NODE_EXTRA_CA_CERTS=config['cert'],
                   FILNIO_QA_FIXTURE_ROOT=config['root'],
                   FILNIO_QA_CONFIG=str(path))
        status = 0
        for suite in ['integration-recovery', 'integration-files', 'integration-transfers']:
            env['FILNIO_QA_REPORT'] = str(report / (suite + '.json'))
            status |= subprocess.call(['node', str(SCRIPTS / (suite + '.mjs'))], env=env, timeout=480)
        return status
    finally:
        for child in children:
            child.terminate()
            child.wait(timeout=10)


if __name__ == '__main__':
    with tempfile.TemporaryDirectory(prefix='filnio-protocol-') as work:
        sys.exit(main(Path(work), Path(sys.argv[1]).resolve()))
