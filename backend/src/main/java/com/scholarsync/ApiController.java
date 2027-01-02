package com.scholarsync;

import java.util.List;
import java.util.Map;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.pdf.PagePdfDocumentReader;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.web.bind.annotation.*;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import java.util.stream.Collectors;
import org.springframework.ai.vectorstore.SearchRequest;
import java.security.Principal;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;


@RestController
@RequestMapping("/api")
public class ApiController {

    private  final ChatClient chat;
    private final VectorStore store;

    ApiController(ChatClient.Builder builder, VectorStore store){
        this.chat = builder.build();
        this.store = store;
    }

    @GetMapping("/hello")
    String hello(){
        return "ScholarSync is running";
    }


//    upload
    @PostMapping("/documents")
    Map<String, Object> upload(@RequestParam MultipartFile file, @RequestParam String role,
                               @RequestParam String department, Principal p) {
        Access me = Access.of(p.getName());
        if (me.role().equals("STUDENT") || !me.roles().contains(role)
                || !me.departments().contains(department)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        String name = file.getOriginalFilename();

        List<Document> pages = new PagePdfDocumentReader(file.getResource()).get().stream().filter(d -> d.getText() != null && !d.getText().isBlank()).toList();
        if(pages.isEmpty()){
            return Map.of("error", "no text found. this may be a scanned PDF");
        }

        pages.forEach(d -> d.getMetadata().put("fileName", name));
        pages.forEach(d -> d.getMetadata().put("role", role));
        pages.forEach(d -> d.getMetadata().put("department", department));

        List<Document> chunks = TokenTextSplitter.builder().withChunkSize(500).build().apply(pages);

        var f = new FilterExpressionBuilder();
        store.delete(f.and(f.eq("fileName", name),
                f.and(f.eq("role", role), f.eq("department", department))).build());

        store.add(chunks);

        return Map.of("fileName", name, "pages", pages.size(), "chunks", chunks.size());

    }

    @GetMapping("/ask")
    Map<String, Object> ask(@RequestParam String q, Principal p) {
        Access me = Access.of(p.getName());
        var f = new FilterExpressionBuilder();
        List<Document> found = store.similaritySearch(SearchRequest.builder()
                .query(q).topK(3).similarityThreshold(0.4)
                .filterExpression(f.and(f.in("role", me.roles()), f.in("department", me.departments())).build())
                .build());
        if (found.isEmpty()) {
            return Map.of("answer", "I could not find this in the documents.", "sources", List.of());
        }

        // 2. Build the context and the source list
        String context = found.stream()
                .map(d -> "[" + d.getMetadata().get("fileName") + ", page "
                        + d.getMetadata().get("page_number") + "]\n" + d.getText())
                .collect(Collectors.joining("\n\n"));
        List<String> sources = found.stream()
                .map(d -> d.getMetadata().get("fileName") + ", page " + d.getMetadata().get("page_number"))
                .distinct()
                .toList();

        // 3. Ask the model
        String answer = chat.prompt()
                .system("You are a study assistant. Explain the answer in 2 to 4 simple sentences using the context.")
                .user("Context:\n" + context + "\n\nQuestion: " + q)
                .call()
                .content();

        return Map.of("answer", answer, "sources", sources);
    }


}