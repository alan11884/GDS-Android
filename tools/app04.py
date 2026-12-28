"""Run python tools/app04.py PATH_TO_GDS_MOBILE with JAVA_HOME and OpenSSL on PATH."""
import os
import secrets
import socket
import ssl
import subprocess
import sys
import tempfile
from contextlib import contextmanager
from http.server import HTTPServer
from pathlib import Path
from threading import Thread
from unittest.mock import patch
from wsgiref.simple_server import make_server, WSGIRequestHandler

ROOT = Path(__file__).resolve().parents[1]
sys.dont_write_bytecode = True


class SecureRequest(WSGIRequestHandler):
    def get_environ(self):
        return dict(super().get_environ(), HTTPS='on')


@contextmanager
def https(server, cert, key):
    with server:
        context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        context.load_cert_chain(cert, key)
        server.socket = context.wrap_socket(server.socket, server_side=True)
        thread = Thread(target=server.serve_forever, args=(0.05,), daemon=True)
        thread.start()
        try:
            yield server
        finally:
            server.shutdown()
            thread.join()


def run(tmp, backend):
    if backend.name.lower() != 'gds-mobile' or not (backend / 'mobile_api/admin11.py').is_file():
        raise ValueError('Se requiere la copia local de GDS-Mobile')
    sys.path.insert(0, str(backend))
    env = os.environ.copy()
    os.environ.update(DJANGO_SETTINGS_MODULE='mysite.settings', SECRET_KEY=secrets.token_urlsafe(48))
    from django.conf import settings
    settings.DATABASES = {'default': {'ENGINE': 'django.db.backends.sqlite3', 'NAME': str(tmp / 'test.sqlite3')}}
    settings.CACHES = {'default': {'BACKEND': 'django.core.cache.backends.locmem.LocMemCache'}}
    settings.EMAIL_BACKEND = 'django.core.mail.backends.locmem.EmailBackend'
    settings.ALLOWED_HOSTS = ['127.0.0.1']
    settings.MEDIA_ROOT = tmp / 'media'
    settings.DEBUG = False
    settings.MOBILE_API_ALLOW_INSECURE_DEV = False
    settings.EXTERNAL_EXPENSES_API_BASE_URL = 'https://parque-api-interna'
    settings.EXTERNAL_EXPENSES_API_PATH = '/api/v1/comprobaciones-viaje/'
    settings.EXTERNAL_EXPENSES_API_TOKEN = 'simulated-expenses'
    from django.core.wsgi import get_wsgi_application
    app = get_wsgi_application()
    from django.core.management import call_command
    from django.contrib.auth import get_user_model
    from dashboard.models import Vehicle, ReportExpense
    from mobile_api.models import AppRelease
    from external_api.test_bidirectional import ParqueHandler

    call_command('migrate', interactive=False, verbosity=0)
    password = secrets.token_urlsafe(24)
    for user, role in [('admin04', 'admin'), ('tech04', 'tecnicos')]:
        get_user_model().objects.create_user(username=user, email=user+'@example.test',
                                             name=user, role=role, password=password)
    Vehicle.objects.create(nombre='Prueba', placas='TEST04')
    # Metadata only. No APK is created, downloaded or stored.
    AppRelease.objects.create(code=15, version='0.13.0', published=True, mandatory=False,
                              notes='APP-05', size=1024, sha256='a'*64)
    cert, key, store = tmp / 'cert.pem', tmp / 'key.pem', tmp / 'trust.jks'
    subprocess.run(['openssl', 'req', '-x509', '-newkey', 'rsa:2048', '-nodes', '-days', '1',
                    '-subj', '/CN=localhost', '-addext', 'subjectAltName=IP:127.0.0.1,DNS:parque-api-interna',
                    '-out', cert, '-keyout', key], check=True, stderr=subprocess.PIPE)
    subprocess.run([Path(env['JAVA_HOME']) / 'bin/keytool', '-importcert', '-noprompt', '-file', cert,
                    '-keystore', store, '-storetype', 'JKS', '-storepass', 'changeit'], check=True)
    local = ('127.0.0.1', 0)
    connect, context = socket.create_connection, ssl.create_default_context

    def simulated(address, *args, **kwargs):
        if address != ('parque-api-interna', 443):
            raise RuntimeError('Destino inesperado')
        return connect(parque.server_address, *args, **kwargs)

    with https(HTTPServer(local, ParqueHandler), cert, key) as parque, \
            https(make_server(*local, app, handler_class=SecureRequest), cert, key) as web, \
            patch('socket.create_connection', simulated), \
            patch('ssl.create_default_context', lambda *, cafile: context(cafile=str(cert))):
        parque.unavailable, parque.queries = False, []
        parque.rows = [dict(
            id=i, viaje_id=i+100, placas='TEST04', gasto_total='268.99', saldo='31.01',
            fondos_entregados=dict(efectivo='300', transferencia='0'),
            gastos=[dict(id=i, origen=source, categoria=category, concepto=category,
                         fecha='2030-05-10', monto=amount, forma_pago='EFECTIVO')
                    for source, category, amount in [('recarga', 'GASOLINA', '199.99'), ('gasto', 'CASETA', '69.00')]]
        ) for i in range(1, 7)]
        env.update(APP04_PORT=str(web.server_port), APP04_PASSWORD=password, APP04_STORE=str(store))
        subprocess.run([ROOT / ('gradlew.bat' if os.name == 'nt' else 'gradlew'), '--offline',
                        ':app:testDebugUnitTest', '--rerun', '--tests', 'com.gds.movil.App04Test', '--console=plain'],
                       cwd=ROOT, env=env, check=True)
    expense = ReportExpense.objects.get()
    assert expense.amount == 69 and expense.report.vehicle.placas == 'TEST04'
    assert expense.report.visitas.get().conductor.username == 'admin04'
    assert (5, 1) in parque.queries
    print('APP-04 OK')


if __name__ == '__main__':
    with tempfile.TemporaryDirectory() as directory:
        try:
            run(Path(directory), Path(sys.argv[1]).resolve())
        finally:
            if 'django.db' in sys.modules:
                from django.db import connections
                connections.close_all()
