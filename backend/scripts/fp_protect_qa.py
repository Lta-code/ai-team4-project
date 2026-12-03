"""Run existing protected workflows with locally supplied QA credentials; no secret output/storage."""
import builtins
import argparse
import getpass
import json
import os
from pathlib import Path
from urllib.request import Request
from urllib.error import HTTPError
import customer_auth_qa
from customer_auth_qa import Client


def run(catalog_only=False):
    base = 'http://127.0.0.1:8080'
    target = Path('target/fp12')
    def credential(prompt, field):
        role = 'ADMIN' if prompt.startswith('ADMIN') else 'STAFF'
        return os.environ['QA_' + role + '_' + field]
    prior_input, prior_getpass = builtins.input, getpass.getpass
    try:
        builtins.input = lambda prompt='': credential(prompt, 'EMAIL')
        getpass.getpass = lambda prompt='': credential(prompt, 'PASSWORD')
        if not catalog_only: customer_auth_qa.run(base, target / 'auth-private.json', True, False)
    finally:
        builtins.input, getpass.getpass = prior_input, prior_getpass
    admin = Client(base)
    value=admin.request('/api/v1/auth/unified-login',dict(identifier=os.environ['QA_ADMIN_EMAIL'],password=os.environ['QA_ADMIN_PASSWORD']))
    token='Bearer '+value['accessToken']
    public=admin.request('/api/v1/products?page=0&pageSize=50')['products']
    management=admin.request('/api/v1/admin/products?page=0&pageSize=50',auth=token)['products']
    active={p['sku']:p for p in management if p['isActive']}
    assert len(public)==len(active)==30
    for p in public:
        assert p['stockQty']==active[p['sku']]['stockQty']
        assert p['attributes']['inventory']==active[p['sku']]['attributes']['inventory']
    p=next(p for p in public if p['sku']=='FP-001')
    request=Request(base+'/api/v1/admin/products/'+p['id'],json.dumps(dict(stockQty=p['stockQty']+1)).encode(),
                    {'Content-Type':'application/json','Authorization':token,'X-Customer-Request':'1'},method='PATCH')
    try:
        response=admin.http.open(request,timeout=15)
    except HTTPError as error:
        response=error
    with response:
        assert response.status==409
        rejected=json.load(response)
    assert rejected['code']=='INVENTORY_CONFLICT'
    fresh=admin.request('/api/v1/products?page=0&pageSize=50')['products']
    assert fresh==public, 'Rejected write must leave public catalog unchanged'
    result=dict(catalog30='RUNTIME_PASS',adminPublicInventoryEquality30='RUNTIME_PASS',
                conflictingStockWrite409='RUNTIME_PASS',catalogUnchangedAfterRejectedWrite='RUNTIME_PASS')
    (target/'catalog-admin.json').write_text(json.dumps(result,indent=2),encoding='utf-8')
    admin.request('/api/v1/auth/logout',{},token)
    print('CATALOG-ADMIN 4/4 RUNTIME_PASS',flush=True)


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--catalog-only',action='store_true')
    run(parser.parse_args().catalog_only)
