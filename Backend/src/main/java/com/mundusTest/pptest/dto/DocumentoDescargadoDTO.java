package com.mundusTest.pptest.dto;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;

/** Bytes y metadatos de una descarga oficial, con detección del formato recibido. */
public record DocumentoDescargadoDTO(String url, String contentType, byte[] bytes) {
  public boolean pdf() {
    return new String(
            bytes, 0, Math.min(bytes.length, 1024), java.nio.charset.StandardCharsets.ISO_8859_1)
        .contains("%PDF-");
  }

  public boolean esHtml() {
    String head =
        new String(
                bytes,
                0,
                Math.min(bytes.length, 4096),
                java.nio.charset.StandardCharsets.ISO_8859_1)
            .toLowerCase(Locale.ROOT);
    return contentType.toLowerCase(Locale.ROOT).contains("html")
        || head.contains("<html")
        || head.contains("<!doctype html");
  }

  public Document html() throws IOException {
    var matcher =
        Pattern.compile("charset\\s*=\\s*\"?([a-z0-9._-]+)", Pattern.CASE_INSENSITIVE)
            .matcher(contentType);
    String charset = matcher.find() && Charset.isSupported(matcher.group(1))
        ? matcher.group(1) : null;
    if (charset == null) {
      try {
        StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes));
      } catch (CharacterCodingException error) {
        charset = "windows-1252";
      }
    }
    return Jsoup.parse(new ByteArrayInputStream(bytes), charset, url);
  }
}
