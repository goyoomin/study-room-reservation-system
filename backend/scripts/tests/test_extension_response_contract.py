"""실제 HTTP 계약 검사기로 새 연장 오류의 상태별 schema와 operation 범위를 검증한다."""
import json
from pathlib import Path
import sys
import unittest
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
from api_contract import ApiContract, ContractViolation
ROOT=Path(__file__).resolve().parents[3]

class ExtensionResponseContractTests(unittest.TestCase):
    def setUp(self):
        self.contract=ApiContract(ROOT/"docs/api.yaml")
    def check(self,status,code):
        path="/api/v1/reservations/{reservationId}/extension"
        data={"type":"about:blank","title":"오류","status":status,"detail":"안전한 설명","instance":"/api/v1/reservations/1/extension","code":code,"message":"안전한 설명","fieldErrors":[],"traceId":"fake-trace"}
        return self.contract.check("patch",path,status,{"Content-Type":"application/problem+json"},json.dumps(data).encode())
    def test_new_time_and_state_codes_are_accepted_by_the_actual_typed_response(self):
        for status,code in [(400,"INVALID_RESERVATION_EXTENSION"),(409,"RESERVATION_EXTENSION_UNAVAILABLE")]:
            with self.subTest(status=status,code=code):
                try: result=self.check(status,code)
                except ContractViolation: self.fail("새 연장 오류가 상태별 HTTP 응답 계약에서 거절됨")
                self.assertEqual(code,result["code"])
        self.assertEqual(frozenset(),self.contract.successful_operations)
    def test_wrong_status_for_a_code_is_still_rejected(self):
        for status,code in [(409,"INVALID_RESERVATION_EXTENSION"),(400,"RESERVATION_EXTENSION_UNAVAILABLE")]:
            with self.subTest(status=status,code=code),self.assertRaises(ContractViolation):self.check(status,code)
    def test_existing_errors_remain_valid_but_other_operations_errors_are_rejected(self):
        self.assertEqual("VALIDATION_ERROR",self.check(400,"VALIDATION_ERROR")["code"])
        self.assertEqual("RESERVATION_CONFLICT",self.check(409,"RESERVATION_CONFLICT")["code"])
        for status,code in [(409,"EMAIL_ALREADY_EXISTS"),(400,"INVALID_RESERVATION_TIME")]:
            with self.subTest(status=status,code=code),self.assertRaises(ContractViolation):self.check(status,code)

if __name__=="__main__":unittest.main()
