package com.minidrive.chunk;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;

import com.minidrive.user.LoggedInUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/chunks")
public class ChunkController {

    private static final int MAX_CHUNK_BYTES = 1024 * 1024;

    private final ChunkService chunkService;

    public ChunkController(ChunkService chunkService) {
        this.chunkService = chunkService;
    }

    @PostMapping("/check")
    public Map<String, List<String>> check(@AuthenticationPrincipal LoggedInUser user,
                                           @Valid @RequestBody CheckRequest request) {
        return Map.of("missing", chunkService.findMissing(
                user.getId(), request.fileId(), request.hashes()));
    }

    @PutMapping("/{hash}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void upload(@AuthenticationPrincipal LoggedInUser user,
                       @PathVariable String hash,
                       InputStream body) throws IOException {
        // Read one byte more than allowed. That is enough to notice a chunk that is too big.
        byte[] bytes = body.readNBytes(MAX_CHUNK_BYTES + 1);
        if (bytes.length > MAX_CHUNK_BYTES) {
            throw new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE, "Chunk is over 1 MB");
        }
        if (bytes.length == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Chunk is empty");
        }

        // Never trust the browser's hash.
        if (!Sha256.hash(bytes).equals(hash)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Hash does not match");
        }

        chunkService.save(user.getId(), hash, bytes);
    }
}
