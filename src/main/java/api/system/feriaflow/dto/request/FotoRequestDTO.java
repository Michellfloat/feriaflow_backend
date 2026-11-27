package api.system.feriaflow.dto.request;

import jakarta.validation.constraints.NotBlank;

/** Data URI (data:image/png|jpeg|webp;base64,...). O front reduz a imagem antes de enviar. */
public record FotoRequestDTO(@NotBlank(message = "A foto Ã© obrigatÃ³ria") String foto) {
}