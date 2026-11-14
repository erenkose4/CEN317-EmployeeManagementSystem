package tr.edu.cu.ems.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * Service katmanı yazılana kadar endpoint gövdeleri için yer tutucu.
 * Yetki katmanı gerçektir: yetkisiz çağrı 403, yetkili çağrı 501 alır.
 * (501 görmek "yetki geçti, iş mantığı henüz yok" demektir.)
 */
final class Stubs {

    private Stubs() {
    }

    static ResponseEntity<Void> notImplemented() {
        return ResponseEntity.status(HttpStatus.NOT_IMPLEMENTED).build();
    }
}
