package com.scholarsync;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class ApiController {

    private  final ChatClient chat;

    ApiController(ChatClient.Builder builder){
        this.chat = builder.build();
    }

    @GetMapping("/hello")
    String hello(){
        return "ScholarSync is running";
    }

    @GetMapping("/chat")
    String chat(@RequestParam String q){
        return chat.prompt().user(q).call().content();
    }
}