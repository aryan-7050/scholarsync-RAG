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

    @GetMapping("/chat")
    String chat(@RequestParam String q){
        return chat.prompt().user(q).call().content();
    }

    @PostMapping("/documents")
    Map<String , Object> upload(@RequestParam MultipartFile file){
        String name = file.getOriginalFilename();

        List<Document> pages = new PagePdfDocumentReader(file.getResource()).get().stream().filter(d -> d.getText() != null && !d.getText().isBlank()).toList();
        if(pages.isEmpty()){
            return Map.of("error", "no text found. this may be a scanned PDF");
        }

        pages.forEach(d -> d.getMetadata().put("fileName", name));

        List<Document> chunks = TokenTextSplitter.builder().withChunkSize(500).build().apply(pages);

        store.delete(new FilterExpressionBuilder().eq("filename", name).build());
        store.add(chunks);

        return Map.of("filename", name , "pages" , pages.size(), "chunks" , chunks.size());

    }

    @GetMapping("/ask")
    Map<String, Object> ask(@RequestParam String q) {
        // 1. Find the most relevant chunks
        List<Document> found = store.similaritySearch(SearchRequest.builder()
                .query(q).topK(5).similarityThreshold(0.4).build());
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
                .system("You are a study assistant. Use the context to answer the question in 3 to 5 simple sentences. "
                        + "Only if the context has nothing about the question, reply exactly: Not found in the notes.")                .user("Context:\n" + context + "\n\nQuestion: " + q)
                .call()
                .content();

        return Map.of("answer", answer, "sources", sources);
    }


}