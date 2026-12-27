"""격리된 API 검사에서 룸 관리·본인 예약·운영 제한의 성공/오류 계약을 확인한다."""
from datetime import timedelta


def verify_management_contract(anonymous, member, admin, sql, *, account, reservation,
                               room_id, tomorrow, availability_path, booking):
    rooms = "/api/v1/admin/rooms"
    room = rooms + "/{roomId}"
    status = room + "/status"
    mine = "/api/v1/reservations/me"
    detail = "/api/v1/reservations/{reservationId}"
    reservation_path = "/api/v1/reservations/" + reservation["id"]
    closures = "/api/v1/admin/closures"
    release = closures + "/{closureId}"
    missing_id = "9223372036854775807"

    # 경로마다 인증/권한을 검사한다. USER에게 ADMIN 권한을 임시 부여하지 않는다.
    admin_operations = [("get", rooms, rooms), ("post", rooms, rooms),
                        ("patch", room, rooms + "/" + room_id),
                        ("patch", status, rooms + "/" + room_id + "/status"),
                        ("get", closures, closures), ("post", closures, closures),
                        ("delete", release, closures + "/" + missing_id)]
    for method, template, path in admin_operations:
        kwargs = {"path": path}
        if method != "get":
            kwargs.update(csrf=True)
            if method != "delete":
                kwargs["body"] = {}
        anonymous.request(method, template, 401, code="AUTHENTICATION_REQUIRED", **kwargs)
        member.request(method, template, 403, code="ACCESS_DENIED", **kwargs)
    for method, template, path in [("get", mine, mine), ("get", detail, reservation_path),
                                   ("delete", detail, reservation_path)]:
        anonymous.request(method, template, 401, path=path, csrf=method == "delete",
                          code="AUTHENTICATION_REQUIRED")

    # 타인의 예약은 ADMIN이어도 개인 예약 API에서는404, CSRF 실패는 별도로403.
    page = member.request("get", mine, 200, path=mine + "?status=ACTIVE")
    assert page["totalElements"] == 1 and page["content"][0]["id"] == reservation["id"]
    assert member.request("get", detail, 200, path=reservation_path)["memberId"] == account["id"]
    member.request("get", mine, 400, path=mine + "?size=0", code="VALIDATION_ERROR")
    member.request("get", detail, 404, path="/api/v1/reservations/" + missing_id,
                   code="RESERVATION_NOT_FOUND")
    for method in ["get", "delete"]:
        admin.request(method, detail, 404, path=reservation_path, csrf=method == "delete",
                      code="RESERVATION_NOT_FOUND")
    member.request("delete", detail, 403, path=reservation_path, code="CSRF_INVALID")

    assert admin.request("get", rooms, 200)["totalElements"] == 1
    room_body = {"name": "운영 계약룸", "location": "가상 시설", "capacity": 4,
                 "description": "검사용", "status": "ACTIVE"}
    admin.request("post", rooms, 403, body=room_body, code="CSRF_INVALID")
    created = admin.request("post", rooms, 201, body=room_body, csrf=True)
    created_path = rooms + "/" + created["id"]
    admin.request("post", rooms, 409, body={**room_body, "name": "  운영 계약룸  "},
                  csrf=True, code="ROOM_NAME_DUPLICATED")
    updated = admin.request("patch", room, 200, path=created_path,
                            body={"capacity": 3, "description": None}, csrf=True)
    assert updated["capacity"] == 3 and updated["description"] is None
    admin.request("patch", room, 400, path=created_path, body={"capacity": 0},
                  csrf=True, code="VALIDATION_ERROR")
    admin.request("patch", room, 404, path=rooms + "/" + missing_id,
                  body={"capacity": 3}, csrf=True, code="ROOM_NOT_FOUND")
    admin.request("patch", room, 409, path=rooms + "/" + room_id,
                  body={"capacity": 1}, csrf=True, code="ROOM_CAPACITY_EXCEEDED")

    # 기존 활성 예약과의 충돌은 제한을 만들거나 기존 예약을 취소하지 않는다.
    closure_body = {"roomId": room_id, "startAt": f"{tomorrow}T12:01:00+09:00",
                    "endAt": f"{tomorrow}T12:02:00+09:00", "reason": "계약 검사 점검"}
    assert admin.request("get", closures, 200)["totalElements"] == 0
    admin.request("post", closures, 403, body=closure_body, code="CSRF_INVALID")
    admin.request("post", closures, 409, body={**closure_body, "startAt": booking["startAt"],
                                               "endAt": booking["endAt"]},
                  csrf=True, code="CLOSURE_CONFLICT")
    admin.request("post", closures, 400, body={**closure_body, "reason": " "},
                  csrf=True, code="VALIDATION_ERROR")
    closure = admin.request("post", closures, 201, body=closure_body, csrf=True)
    release_path = closures + "/" + closure["id"]
    operator_id = admin.request("get", "/api/v1/auth/me", 200)["id"]
    assert closure["status"] == "ACTIVE" and closure["createdBy"] == operator_id
    assert closure["releasedAt"] is None and closure["releasedBy"] is None
    admin.request("post", closures, 409, body=closure_body, csrf=True, code="CLOSURE_CONFLICT")
    filtered = admin.request("get", closures, 200, path=closures + "?roomId=" + room_id + "&status=ACTIVE")
    assert filtered["totalElements"] == 1 and filtered["content"][0]["id"] == closure["id"]
    assert len(anonymous.request("get", "/api/v1/rooms/{roomId}/availability", 200,
                                 path=availability_path)["slots"]) == 23
    # 제한과 겹치는 일반 예약도 만들 수 없다.
    member.request("post", "/api/v1/reservations", 409,
                   body={**booking, "startAt": f"{tomorrow}T12:00:00+09:00",
                         "endAt": f"{tomorrow}T12:30:00+09:00"}, csrf=True,
                   code="RESERVATION_CONFLICT")
    admin.request("delete", release, 403, path=release_path, code="CSRF_INVALID")
    admin.request("delete", release, 204, path=release_path, csrf=True)
    first = sql("SELECT released_at::text FROM closures WHERE id=" + closure["id"] + ";")
    admin.request("delete", release, 204, path=release_path, csrf=True)
    assert sql("SELECT released_at::text FROM closures WHERE id=" + closure["id"] + ";") == first
    released = admin.request("get", closures, 200, path=closures + "?status=RELEASED")
    assert released["totalElements"] == 1 and released["content"][0]["releasedBy"] == operator_id
    assert released["content"][0]["releasedAt"] is not None
    admin.request("delete", release, 404, path=closures + "/" + missing_id,
                  csrf=True, code="CLOSURE_NOT_FOUND")
    assert len(anonymous.request("get", "/api/v1/rooms/{roomId}/availability", 200,
                                 path=availability_path)["slots"]) == 24

    # D15: 일반 예약14일과 별개로 30일을 넘는 운영 제한도 허용한다.
    long_closure = admin.request("post", closures, 201, csrf=True,
                                 body={**closure_body, "roomId": created["id"],
                                       "startAt": f"{tomorrow + timedelta(days=20)}T23:01:00+09:00",
                                       "endAt": f"{tomorrow + timedelta(days=52)}T00:02:00+09:00"})
    admin.request("delete", release, 204, path=closures + "/" + long_closure["id"], csrf=True)

    # 비활성화해도 기존 예약은 보존되고, 소유자는 조회·취소할 수 있다.
    inactive = admin.request("patch", status, 200, path=rooms + "/" + room_id + "/status",
                             body={"status": "INACTIVE"}, csrf=True)
    assert inactive["status"] == "INACTIVE"
    assert anonymous.request("get", "/api/v1/rooms", 200)["totalElements"] == 1
    anonymous.request("get", "/api/v1/rooms/{roomId}", 404,
                       path="/api/v1/rooms/" + room_id, code="ROOM_NOT_FOUND")
    member.request("post", "/api/v1/reservations", 409, body=booking, csrf=True, code="ROOM_INACTIVE")
    admin.request("post", closures, 409, body=closure_body, csrf=True, code="ROOM_INACTIVE")
    assert member.request("get", detail, 200, path=reservation_path)["status"] == "ACTIVE"
    member.request("delete", detail, 204, path=reservation_path, csrf=True)
    cancelled = member.request("get", detail, 200, path=reservation_path)
    assert cancelled["status"] == "CANCELLED" and cancelled["cancelledBy"] == account["id"]
    assert cancelled["cancelledAt"] is not None
    member.request("delete", detail, 204, path=reservation_path, csrf=True)
    repeated = member.request("get", detail, 200, path=reservation_path)
    assert repeated["cancelledAt"] == cancelled["cancelledAt"]
    cancelled_page = member.request("get", mine, 200, path=mine + "?status=CANCELLED")
    assert cancelled_page["totalElements"] == 1 and cancelled_page["content"][0]["id"] == reservation["id"]
    assert member.request("get", mine, 200, path=mine + "?status=ACTIVE")["totalElements"] == 0
    active = admin.request("patch", status, 200, path=rooms + "/" + room_id + "/status",
                           body={"status": "ACTIVE"}, csrf=True)
    assert active["status"] == "ACTIVE"
    assert len(anonymous.request("get", "/api/v1/rooms/{roomId}/availability", 200,
                                 path=availability_path)["slots"]) == 26
    # 처음 예약은 논리 취소로 보존하고 같은 구간에 새 예약1개만 남긴다.
    replacement = member.request("post", "/api/v1/reservations", 201, body=booking, csrf=True)
    assert replacement["id"] != reservation["id"]
    assert len(anonymous.request("get", "/api/v1/rooms/{roomId}/availability", 200,
                                 path=availability_path)["slots"]) == 24
    assert sql("SELECT count(*) FROM reservations WHERE status='CANCELLED' AND cancelled_by=" + account["id"] + ";") == "1"
    assert sql("SELECT count(*) FROM closures WHERE status='RELEASED' AND released_by=" + operator_id + ";") == "2"
    assert sql("SELECT count(*) FROM audit_logs WHERE resource_type='CLOSURE' AND action IN ('CLOSURE_CREATED','CLOSURE_RELEASED');") == "4"
    print("PASS: 룸 관리·본인 예약·분 단위/장기 제한 성공/권한/충돌·반복204·가용성26→24→23→24→26·감사4", flush=True)
