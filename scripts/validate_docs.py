from pathlib import Path
import re,yaml,json
from jsonschema import Draft202012Validator,FormatChecker
from openapi_spec_validator import validate
s=yaml.safe_load(Path('docs/api.yaml').read_text());validate(s)
assert s['openapi']=='3.1.0'
expected={
 ('get','/auth/csrf'),('post','/auth/signup'),('post','/auth/login'),('post','/auth/logout'),('get','/auth/me'),
 ('get','/rooms'),('get','/rooms/{roomId}'),('get','/rooms/{roomId}/availability'),
 ('patch','/reservations/{reservationId}/extension'),('post','/reservations'),('get','/reservations/me'),('get','/reservations/{reservationId}'),('delete','/reservations/{reservationId}'),
 ('get','/admin/rooms'),('post','/admin/rooms'),('patch','/admin/rooms/{roomId}'),('patch','/admin/rooms/{roomId}/status'),
 ('get','/admin/reservations'),('get','/admin/closures'),('post','/admin/closures'),('delete','/admin/closures/{closureId}')}
actual={(m,p.removeprefix('/api/v1')) for p,ms in s['paths'].items() for m in ms}
assert actual==expected,(actual^expected)
assert all(p.startswith('/api/v1/') for p in s['paths'])
ids=[];writes=0
for p,ms in s['paths'].items():
 for method,op in ms.items():
  ids.append(op['operationId'])
  assert set(re.findall(r'\{([^}]+)\}',p))=={x['name'] for x in op.get('parameters',[]) if x.get('in')=='path' and x.get('required')}
  if '/admin/' in p:assert op['security'] and 'ADMIN' in op['description']
  if method in ['post','patch','delete']:
   writes+=1;assert any(x.get('name')=='X-CSRF-TOKEN' and x.get('required') for x in op.get('parameters',[]))
  if method=='delete' or p.endswith('/auth/logout'):
   assert '204' in op['responses'] and 'content' not in op['responses']['204']
  codes=op['x-error-codes']
  for c in codes:assert str(s['x-error-codes'][c]['httpStatus']) in op['responses'],(p,c)
assert len(ids)==len(set(ids))==21
refs=0

def walk(v):
 global refs
 if isinstance(v,dict):
  assert 'nullable' not in v
  if '$ref' in v:
   cur=s
   for part in v['$ref'].split('/')[1:]:cur=cur[part]
   refs+=1
  for x in v.values():walk(x)
 elif isinstance(v,list):
  for x in v:walk(x)
walk(s)
assert s['x-booking-policy']=={'timezone':'Asia/Seoul','open':'09:00','close':'22:00','slotMinutes':30,'minReservationMinutes':30,'maxReservationMinutes':180,'bookingWindowDays':14,'maxClosureMinutes':None}
C=s['components']['schemas']
assert C['Room']['properties']['status']['enum']==['ACTIVE','INACTIVE']
assert C['Reservation']['properties']['status']['enum']==['ACTIVE','CANCELLED']
assert C['Closure']['properties']['status']['enum']==['ACTIVE','RELEASED']
assert C['AdminReservation']['properties'].get('email') is None
assert all(n not in C['Reservation']['properties'] for n in ['startsAt','endsAt','attendees'])
assert 'passwordConfirmation' in C['SignupRequest']['required']
assert 'passwordConfirm' not in C['SignupRequest']['properties']
case_count=0

def check(name,data,valid):
 global case_count
 schema={'$ref':'#/components/schemas/'+name,'components':s['components']}
 errors=list(Draft202012Validator(schema,format_checker=FormatChecker()).iter_errors(data))
 assert (not errors)==valid,(name,data,[e.message for e in errors])
 case_count+=1
base={'roomId':'9007199254740993','startAt':'2027-01-05T10:00:00+09:00','endAt':'2027-01-05T10:30:00+09:00','attendeeCount':1}
check('ReservationCreateRequest',base,True)
for update in [{'roomId':1},{'attendeeCount':0},{'attendeeCount':101},{'memberId':'1'},{'startAt':'2027-01-05T10:00:00'}]:check('ReservationCreateRequest',{**base,**update},False)
check('RoomPatchRequest',{},False)
check('RoomPatchRequest',{'description':None},True)
check('RoomPatchRequest',{'status':'ACTIVE'},False)
check('RoomPatchRequest',{'name':'   '},False)
check('SignupRequest',{'name':'가','email':'demo@example.invalid','password':'fake-example-123','passwordConfirmation':'fake-example-123'},False)
check('SignupRequest',{'name':'가상','email':' DEMO@example.invalid ','password':'fake-example-123','passwordConfirmation':'fake-example-123'},True)
check('SignupRequest',{'name':'가상','email':'demo@example.invalid','password':'short','passwordConfirmation':'short'},False)
check('Id','9223372036854775807',True)
check('Id','0',False)
check('SignupRequest',{'name':'가상','email':'demo@example.invalid','password':'fake-example-123','passwordConfirm':'fake-example-123'},False)
for status,r in s['components']['responses'].items():
 assert 'application/problem+json' in r['content']
 if status in ['429','503']:assert 'Retry-After' in r['headers']
links=0
for p in [Path('README.md'),*Path('docs').rglob('*.md')]:
 for t in re.findall(r'\]\(([^)]+)\)',p.read_text()):
  if '://' not in t and not t.startswith('#'):
   assert (p.parent/t.split('#')[0]).exists(),(p,t);links+=1
result={'openapi':'PASS','operations':len(ids),'schemas':len(C),'csrf_writes':writes,'local_references':refs,'contract_cases':case_count,'markdown_links':links,'error_codes':len(s['x-error-codes']),'state_field_policy_checks':'PASS'}
print(json.dumps(result,ensure_ascii=False,indent=2))
