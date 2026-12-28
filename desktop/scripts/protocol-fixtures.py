"""Disposable loopback SFTP/FTP/FTPS servers for integration tests.
Install asyncssh, pyftpdlib and pyopenssl in a separate QA venv.
No production account or data is used. Run each protocol in its own process.
"""
import asyncio, json, logging, os, sys
from pathlib import Path
import asyncssh
import signal

signal.signal(signal.SIGTERM, lambda *_: sys.exit(0))

config = json.loads(Path(sys.argv[1]).read_text())
protocol = sys.argv[2]
root = Path(config['root']) / protocol
root.mkdir(parents=True, exist_ok=True)
logging.disable(logging.CRITICAL)

if protocol == 'sftp':
    class Server(asyncssh.SSHServer):
        def begin_auth(self, username): return True
        def password_auth_supported(self): return True
        def validate_password(self, username, password):
            return username == config['username'] and password == config['password']
    class RecoverySFTP(asyncssh.SFTPServer):
        def __init__(self, chan):
            super().__init__(chan, chroot=str(root))

        async def read(self, file_obj, offset, size):
            # The handshake lives outside every served directory. Only the
            # recovery fixture can arm it, and the next connection reads normally.
            if offset >= 512 * 1024 and Path(os.fsdecode(file_obj.name)).name == 'fixture-recovery.bin':
                arm = root.parent / 'recovery-arm'
                if arm.exists():
                    arm.unlink()
                    (root.parent / 'recovery-paused').write_text(str(offset))
                    for _ in range(1500):
                        if (root.parent / 'recovery-drop').exists():
                            self.connection.abort()
                            (root.parent / 'recovery-aborted').write_text(str(offset))
                            return b''
                        await asyncio.sleep(.02)
                    raise asyncssh.SFTPFailure('recovery handshake timeout')
            return super().read(file_obj, offset, size)

    async def run():
        key = asyncssh.generate_private_key('ssh-rsa')
        Path(str(sys.argv[1]) + '.sftp-fingerprint').write_text(key.get_fingerprint('sha256'))
        await asyncssh.create_server(Server, '127.0.0.1', config['sftp'],
            server_host_keys=[key],
            sftp_factory=RecoverySFTP)
        print('sftp ready', flush=True)
        await asyncio.Event().wait()
    asyncio.run(run())
else:
    from pyftpdlib.authorizers import DummyAuthorizer
    from pyftpdlib.handlers import FTPHandler, TLS_FTPHandler
    from pyftpdlib.servers import FTPServer
    auth = DummyAuthorizer()
    auth.add_user(config['username'], config['password'], str(root), perm='elradfmwMT')
    handler = type('Handler', (TLS_FTPHandler if protocol == 'ftps' else FTPHandler,), {})
    handler.authorizer = auth
    handler.passive_ports = range(18300 if protocol == 'ftp' else 18310, 18310 if protocol == 'ftp' else 18320)
    handler.masquerade_address = '127.0.0.1'
    if protocol == 'ftps':
        handler.certfile = config['cert']
        handler.keyfile = config['key']
        handler.tls_control_required = True
        handler.tls_data_required = True
    print(protocol+' ready', flush=True)
    FTPServer(('127.0.0.1', config[protocol]), handler).serve_forever()
