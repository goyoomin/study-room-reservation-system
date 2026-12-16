package com.studyroom.admin.reservations;

import java.time.*;
import java.util.Set;
import org.springframework.util.MultiValueMap;

record AdminReservationQuery(Instant from, Instant until, Long roomId, String status, String order, int page, int size) {
    static final Set<String> KEYS=Set.of("startDate","endDate","roomId","status","sort","page","size");
    static AdminReservationQuery parse(MultiValueMap<String,String> input, Clock clock, ZoneId zone) {
        try {
            for(var key:input.keySet()) if(!KEYS.contains(key)||input.get(key).size()!=1) throw new InvalidQuery();
            String start=input.getFirst("startDate"), end=input.getFirst("endDate");
            LocalDate first,last;
            if(start==null&&end==null) {first=LocalDate.now(clock.withZone(zone));last=first.plusDays(6);}
            else {first=date(start);last=date(end);}
            if(last.isBefore(first)||java.time.temporal.ChronoUnit.DAYS.between(first,last)>=90) throw new InvalidQuery();
            String rawRoom=input.getFirst("roomId");Long room=null;
            if(rawRoom!=null) {if(!rawRoom.matches("[1-9][0-9]{0,18}")) throw new InvalidQuery();room=Long.parseLong(rawRoom);}
            String status=input.getFirst("status");
            if(status!=null&&!Set.of("ACTIVE","CANCELLED").contains(status)) throw new InvalidQuery();
            String sort=input.getFirst("sort");
            String order=sort==null?"start_at ASC, id ASC":switch(sort) {
                case "startAt,asc" -> "start_at ASC, id ASC";
                case "startAt,desc" -> "start_at DESC, id DESC";
                case "createdAt,desc" -> "created_at DESC, id DESC";
                default -> throw new InvalidQuery();
            };
            int page=integer(input.getFirst("page"),0), size=integer(input.getFirst("size"),20);
            if(size<1||size>100) throw new InvalidQuery();
            return new AdminReservationQuery(first.atStartOfDay(zone).toInstant(),last.plusDays(1).atStartOfDay(zone).toInstant(),room,status,order,page,size);
        } catch(DateTimeException|NumberFormatException e) {throw new InvalidQuery();}
    }
    private static LocalDate date(String value) {
        if(value==null||!value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) throw new InvalidQuery();
        var date=LocalDate.parse(value);if(date.getYear()<1)throw new InvalidQuery();return date;
    }
    private static int integer(String value,int fallback) {
        if(value==null)return fallback;if(!value.matches("[0-9]{1,10}"))throw new InvalidQuery();return Integer.parseInt(value);
    }
    static final class InvalidQuery extends RuntimeException {}
}
