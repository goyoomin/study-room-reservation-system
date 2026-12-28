import json
from pathlib import Path
import unittest
import yaml
from jsonschema import Draft202012Validator, FormatChecker

class ExtensionContractTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.spec=yaml.safe_load(Path("docs/api.yaml").read_text())
    def valid(self,name,data):
        self.assertIn(name,self.spec["components"]["schemas"],"연장 계약 schema 누락")
        schema={"$ref":"#/components/schemas/"+name,"components":self.spec["components"]}
        return not list(Draft202012Validator(schema,format_checker=FormatChecker()).iter_errors(data))
    def test_accepts_offset_end_and_rejects_coercion_missing_or_forged_fields(self):
        self.assertTrue(self.valid("ReservationExtensionRequest",{"endAt":"2027-01-05T12:00:00+09:00"}))
        for data in [{},{"endAt":None},{"endAt":1},{"endAt":"2027-01-05T12:00:00"},{"endAt":"broken"},{"endAt":"2027-01-05T12:00:00Z","originalEndAt":"2027-01-05T11:30:00Z"}]:
            with self.subTest(data=data):self.assertFalse(self.valid("ReservationExtensionRequest",data))
    def test_reservation_requires_the_effective_original_as_offset_timestamp(self):
        data={"id":"9007199254740993","memberId":"1","roomId":"1","roomName":"가상룸","startAt":"2027-01-05T10:00:00+09:00","endAt":"2027-01-05T12:00:00+09:00","originalEndAt":"2027-01-05T11:00:00+09:00","attendeeCount":2,"status":"ACTIVE","createdAt":"2027-01-01T00:00:00Z","updatedAt":"2027-01-02T00:00:00Z","cancelledAt":None,"cancelledBy":None}
        self.assertTrue(self.valid("Reservation",data))
        for update in [{"originalEndAt":None},{"originalEndAt":"2027-01-05T11:00:00"}]:
            with self.subTest(update=update):self.assertFalse(self.valid("Reservation",{**data,**update}))
        del data["originalEndAt"];self.assertFalse(self.valid("Reservation",data))

    def test_problem_accepts_new_time_and_state_errors(self):
        for code,status in [("INVALID_RESERVATION_EXTENSION",400),("RESERVATION_EXTENSION_UNAVAILABLE",409)]:
            data={"type":"about:blank","title":"예약 오류","status":status,"detail":"안전한 설명","instance":"/api/v1/reservations/1/extension","code":code,"message":"안전한 설명","fieldErrors":[],"traceId":"fake-trace"}
            with self.subTest(code=code):self.assertTrue(self.valid("Problem",data))

if __name__=="__main__":unittest.main()
