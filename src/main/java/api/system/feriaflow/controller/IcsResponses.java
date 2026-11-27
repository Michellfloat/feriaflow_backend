package api.system.feriaflow.controller;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import api.system.feriaflow.service.CalendarioIcsService.Arquivo;

final class IcsResponses {

    private IcsResponses() {
    }

    static ResponseEntity<byte[]> de(Arquivo arquivo) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("text/calendar;charset=UTF-8"))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(arquivo.nome()).build().toString())
                .body(arquivo.conteudo());
    }
}