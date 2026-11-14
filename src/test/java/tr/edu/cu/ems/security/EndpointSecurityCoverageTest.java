package tr.edu.cu.ems.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * "Unutulan endpoint = açık kapı" riskine karşı güvenlik ağı. Controller'a eklenen her yeni
 * endpoint'in adlandırılmış bir politika taşımasını zorunlu kılar; aksi halde derleme/test kırılır.
 */
class EndpointSecurityCoverageTest {

    private static final String WEB_PACKAGE = "tr.edu.cu.ems.web";
    private static final Pattern HAS_AUTHORITY = Pattern.compile("hasAuthority\\('([A-Z_]+)'\\)");
    private static final Pattern AUTHZ_CALL = Pattern.compile("@authz\\.(\\w+)\\(");
    private static final Pattern SPEL_PARAM = Pattern.compile("#(\\w+)");

    // ------------------------------------------------------------------ 1) her endpoint korunuyor

    @Test
    void everyEndpointDeclaresANamedPolicy() throws Exception {
        List<Class<?>> controllers = controllers();
        assertTrue(controllers.size() >= 7, "Controller'lar bulunamadı (test boşuna geçmesin): " + controllers);

        Set<String> namedPolicies = policyConstants().values().stream().collect(java.util.stream.Collectors.toSet());
        List<String> problems = new ArrayList<>();
        int endpointCount = 0;

        for (Class<?> controller : controllers) {
            for (Method method : controller.getDeclaredMethods()) {
                if (!isEndpoint(method)) {
                    continue;
                }
                endpointCount++;
                String where = controller.getSimpleName() + "." + method.getName();

                PreAuthorize pre = method.getAnnotation(PreAuthorize.class);
                if (pre == null) {
                    pre = controller.getAnnotation(PreAuthorize.class);
                }
                if (pre == null) {
                    problems.add(where + ": @PreAuthorize YOK (herhangi bir giriş yapmış kullanıcı erişebilir!)");
                    continue;
                }
                if (!namedPolicies.contains(pre.value())) {
                    problems.add(where + ": Policies sabiti kullanılmıyor, elle yazılmış ifade: " + pre.value());
                    continue;
                }
                // SpEL'deki #parametre adları metot parametreleriyle eşleşmeli (aksi halde çalışma zamanında hata/ret).
                Matcher m = SPEL_PARAM.matcher(pre.value());
                while (m.find()) {
                    String param = m.group(1);
                    boolean exists = Arrays.stream(method.getParameters())
                            .anyMatch(p -> p.isNamePresent() && p.getName().equals(param));
                    if (!exists) {
                        problems.add(where + ": SpEL '#" + param + "' adlı metot parametresi yok "
                                + "(derleyici -parameters ile çalışmalı)");
                    }
                }
            }
        }
        assertTrue(endpointCount >= 30, "Beklenenden az endpoint bulundu: " + endpointCount);
        assertTrue(problems.isEmpty(), "Korumasız/hatalı endpoint'ler:\n  " + String.join("\n  ", problems));
    }

    // ------------------------------------------------------------------ 2) politika sabitleri tutarlı

    @Test
    void everyAuthorityInPoliciesIsARealPermission() {
        Set<String> permissionNames = new HashSet<>();
        for (Permission p : Permission.values()) {
            permissionNames.add(p.name());
        }
        for (var entry : policyConstants().entrySet()) {
            Matcher m = HAS_AUTHORITY.matcher(entry.getValue());
            while (m.find()) {
                assertTrue(permissionNames.contains(m.group(1)),
                        "Policies." + entry.getKey() + " var olmayan izne atıf yapıyor: " + m.group(1));
            }
        }
    }

    @Test
    void everyAuthzCallInPoliciesIsARealPolicyMethod() {
        Set<String> methods = new HashSet<>();
        for (Method m : AuthorizationPolicies.class.getDeclaredMethods()) {
            if (Modifier.isPublic(m.getModifiers())
                    && Arrays.equals(m.getParameterTypes(), new Class<?>[] {Authentication.class, Long.class})) {
                methods.add(m.getName());
            }
        }
        for (var entry : policyConstants().entrySet()) {
            Matcher m = AUTHZ_CALL.matcher(entry.getValue());
            while (m.find()) {
                assertTrue(methods.contains(m.group(1)),
                        "Policies." + entry.getKey() + " var olmayan politika metoduna atıf yapıyor: " + m.group(1));
            }
        }
    }

    @Test
    void policyExpressionsAreUniqueAndNonEmpty() {
        var constants = policyConstants();
        assertTrue(constants.size() >= 30, "Politika sabitleri bulunamadı: " + constants.size());
        assertEquals(constants.size(), constants.values().stream().distinct().count(),
                "İki farklı sabit aynı ifadeyi içeriyor");
    }

    // ------------------------------------------------------------------ yardımcılar

    private static java.util.Map<String, String> policyConstants() {
        java.util.Map<String, String> result = new java.util.TreeMap<>();
        for (Field f : Policies.class.getDeclaredFields()) {
            if (Modifier.isPublic(f.getModifiers()) && Modifier.isStatic(f.getModifiers()) && f.getType() == String.class) {
                try {
                    result.put(f.getName(), (String) f.get(null));
                } catch (IllegalAccessException e) {
                    throw new IllegalStateException(e);
                }
            }
        }
        return result;
    }

    private static boolean isEndpoint(Method m) {
        return m.isAnnotationPresent(GetMapping.class) || m.isAnnotationPresent(PostMapping.class)
                || m.isAnnotationPresent(PutMapping.class) || m.isAnnotationPresent(PatchMapping.class)
                || m.isAnnotationPresent(DeleteMapping.class) || m.isAnnotationPresent(RequestMapping.class);
    }

    /** web paketindeki @RestController sınıflarını sınıf yolundan bulur (Spring bağlamı gerekmez). */
    private static List<Class<?>> controllers() throws Exception {
        String path = WEB_PACKAGE.replace('.', '/');
        Enumeration<URL> urls = Thread.currentThread().getContextClassLoader().getResources(path);
        List<Class<?>> result = new ArrayList<>();
        while (urls.hasMoreElements()) {
            URL url = urls.nextElement();
            if (!"file".equals(url.getProtocol())) {
                continue;
            }
            Path dir = Path.of(url.toURI());
            try (Stream<Path> files = Files.walk(dir)) {
                for (Path f : files.filter(p -> p.toString().endsWith(".class")).toList()) {
                    String relative = dir.relativize(f).toString().replace(File.separatorChar, '.');
                    if (relative.contains(" ")) continue; // Ignore external backup copies, not JVM class names.
                    Class<?> c = Class.forName(WEB_PACKAGE + "." + relative.substring(0, relative.length() - ".class".length()));
                    if (c.isAnnotationPresent(RestController.class)) {
                        result.add(c);
                    }
                }
            }
        }
        return result;
    }
}
