package tech.kayys.cifr.sandbox.docker;

import java.util.Objects;
import java.util.regex.Pattern;

/** Immutable Docker image reference pinned to a SHA-256 manifest digest. */
public record DockerImageReference(String value) {

    private static final Pattern PINNED_IMAGE = Pattern.compile(
            "(?i)^[a-z0-9][a-z0-9._:/-]*@sha256:[a-f0-9]{64}$");

    public DockerImageReference {
        Objects.requireNonNull(value, "value");
        value = value.trim();
        if (!PINNED_IMAGE.matcher(value).matches()) {
            throw new IllegalArgumentException(
                    "verification image must use a repository@sha256:<64-hex-digest> reference");
        }
        if (value.contains("..") || value.contains("//")) {
            throw new IllegalArgumentException("verification image reference contains an invalid path segment");
        }
    }
}
