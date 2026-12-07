package com.studyroom.auth;

import com.studyroom.StudyRoomApplication;
import com.studyroom.member.Member;
import java.util.Arrays;
import java.util.TimeZone;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;

/** DB 자격 증명을 가진 운영자가 로컬에서만 실행한다. 비밀번호를 인수/로그로 전달하지 않는다. */
public final class AccountAdminCommand {
    private AccountAdminCommand() {}
    public static void main(String[] args) {
        int exit = run(args);
        if (exit != 0) System.exit(exit);
    }
    static int run(String[] args) {
        if (args.length != 1 || !(args[0].equals("bootstrap-admin") || args[0].equals("set-role"))) {
            System.err.println("사용법: accountAdmin --args=bootstrap-admin 또는 --args=set-role"); return 2;
        }
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        try (var context = new SpringApplicationBuilder(StudyRoomApplication.class).web(WebApplicationType.NONE)
                .properties("spring.main.banner-mode=off", "logging.level.root=OFF").run()) {
            var admin = context.getBean(AccountAdminService.class);
            if (args[0].equals("bootstrap-admin")) {
                admin.bootstrap(required("STUDYROOM_ADMIN_EMAIL"), required("STUDYROOM_ADMIN_NAME"), secret("STUDYROOM_ADMIN_PASSWORD"));
            } else {
                Member.Role next;
                try { next = Member.Role.valueOf(required("STUDYROOM_TARGET_ROLE")); }
                catch (IllegalArgumentException e) { throw new IllegalStateException("권한 입력을 확인해 주세요."); }
                admin.changeRole(required("STUDYROOM_OPERATOR_EMAIL"), secret("STUDYROOM_OPERATOR_PASSWORD"), required("STUDYROOM_TARGET_EMAIL"), next);
            }
            System.out.println("계정 관리 작업을 완료했습니다."); return 0;
        } catch (Exception e) {
            // 부트/DB 오류의 내부 원인이나 입력값을 콘솔에 출력하지 않는다.
            System.err.println("계정 관리 작업에 실패했습니다. 입력·권한·DB 연결 및 마지막 운영자 조건을 확인해 주세요."); return 1;
        }
    }
    private static String required(String key) {
        String value = System.getenv(key);
        if (value == null || value.isBlank()) throw new IllegalStateException("필수 환경변수를 확인해 주세요.");
        return value;
    }
    private static String secret(String key) {
        String value = System.getenv(key);
        if (value != null && !value.isEmpty()) return value;
        var console = System.console();
        if (console == null) throw new IllegalStateException("보안 입력 또는 환경변수가 필요합니다.");
        char[] chars = console.readPassword("비밀번호: ");
        if (chars == null) throw new IllegalStateException("보안 입력이 취소되었습니다.");
        try { return new String(chars); } finally { Arrays.fill(chars, '\0'); }
    }
}
