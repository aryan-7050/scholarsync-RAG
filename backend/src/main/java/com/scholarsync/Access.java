package com.scholarsync;

import java.util.List;

public record Access(String role, String department) {
    public static Access of(String username){
        return switch (username){
            case "hod" -> new Access("HOD" , "CS");
            case "teacher" -> new Access("TEACHER" , "CS");
            default -> new Access("STUDENT" , "CS");
        };
    }
    public List<Object> roles(){
        return switch (role){
            case"HOD" -> List.of("STUDENT" , "TEACHER" , "HOD");
            case "TEACHER" -> List.of("STUDENT" , "TEACHER");
            default -> List.of("STUDENT");
        };
    }
    public List<Object> departments(){
        return List.of(department, "ALL");
    }
}