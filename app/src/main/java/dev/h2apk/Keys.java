package dev.h2apk;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.GeneralSecurityException;
import java.util.regex.Pattern;

final class Keys {
    static final String DEFAULT_NAME = "H2APK";
    private static final Pattern NAME = Pattern.compile("[\\p{L}\\p{N} ._-]{1,64}");

    private Keys() {
    }

    static String checkName(String raw) throws BuildException {
        String n = raw.trim();
        if (n.isEmpty()) {
            return DEFAULT_NAME;
        }
        if (!NAME.matcher(n).matches()) {
            throw new BuildException("Некорректное имя ключа: допустимы буквы, цифры, пробел, «.», «_», «-», до 64 символов");
        }
        return n;
    }

    static Signer load(File f) throws GeneralSecurityException, IOException {
        if (!f.isFile()) {
            return null;
        }
        try (InputStream in = new FileInputStream(f)) {
            return Signer.load(Io.readAll(in, 1 << 16));
        }
    }

    static Signer create(File f, String name) throws BuildException, GeneralSecurityException, IOException {
        Signer s = Signer.create(checkName(name));
        File tmp = new File(f.getPath() + ".tmp");
        Io.write(tmp, s.export());
        if (!tmp.renameTo(f)) {
            tmp.delete();
            throw new IOException("Не удалось сохранить ключ");
        }
        return s;
    }

    static Signer loadOrCreate(File f) throws GeneralSecurityException, IOException {
        try {
            Signer s = load(f);
            if (s != null) {
                return s;
            }
        } catch (GeneralSecurityException | IOException e) {
            f.delete();
        }
        try {
            return create(f, DEFAULT_NAME);
        } catch (BuildException e) {
            throw new GeneralSecurityException(e.getMessage(), e);
        }
    }
}
