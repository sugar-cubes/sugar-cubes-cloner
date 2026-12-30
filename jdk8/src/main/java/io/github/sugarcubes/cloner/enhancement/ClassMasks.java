/*
 * Copyright 2017-2026 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.github.sugarcubes.cloner.enhancement;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Classes which get copy constructors, listed by masks in the resources {@value #RESOURCE}: a project lists its own
 * classes, the build tools add copy constructors to them at build time, the cloner agent when they are loaded.
 *
 * <p>The resource is a text file in UTF-8 (a byte order mark is skipped), one mask per line, {@code #} starts a
 * comment. Masks have the syntax of ProGuard/R8 class filters: {@code ?} - any character but a dot, {@code *} - any
 * characters but dots, {@code **} - any characters, {@code !} before a mask - exclusion. A binary class name matches if
 * it matches some mask and no exclusion.</p>
 *
 * @author Maxim Butov
 */
public final class ClassMasks {

    /**
     * Name of the resources with the masks.
     */
    public static final String RESOURCE = "META-INF/sugar-cubes-cloner/copy-constructors";

    private static final String BYTE_ORDER_MARK = "\uFEFF";

    /**
     * Matches nothing.
     */
    public static final ClassMasks NONE = new ClassMasks(Collections.emptyList(), Collections.emptyList());

    private final List<Pattern> includes;

    private final List<Pattern> excludes;

    private ClassMasks(List<Pattern> includes, List<Pattern> excludes) {
        this.includes = includes;
        this.excludes = excludes;
    }

    /**
     * Creates the filter from masks.
     *
     * @param masks masks, exclusions start with {@code !}
     * @return filter
     * @throws IllegalArgumentException if a mask is invalid
     */
    public static ClassMasks of(Collection<String> masks) {
        List<Pattern> includes = new ArrayList<>();
        List<Pattern> excludes = new ArrayList<>();
        for (String mask : masks) {
            if (mask.startsWith("!")) {
                excludes.add(compile(mask.substring(1)));
            }
            else {
                includes.add(compile(mask));
            }
        }
        return new ClassMasks(includes, excludes);
    }

    private static Pattern compile(String mask) {
        if (!isValid(mask)) {
            throw new IllegalArgumentException(String.format("Invalid class name mask '%s'.", mask));
        }
        StringBuilder regex = new StringBuilder();
        for (int i = 0; i < mask.length(); i++) {
            char c = mask.charAt(i);
            if (c == '*') {
                boolean any = i + 1 < mask.length() && mask.charAt(i + 1) == '*';
                regex.append(any ? ".*" : "[^.]*");
                i += any ? 1 : 0;
            }
            else if (c == '?') {
                regex.append("[^.]");
            }
            else {
                regex.append(Pattern.quote(String.valueOf(c)));
            }
        }
        return Pattern.compile(regex.toString());
    }

    /**
     * Tells whether the mask consists of the characters of class names and of the wildcards.
     */
    private static boolean isValid(String mask) {
        if (mask.isEmpty()) {
            return false;
        }
        for (int i = 0; i < mask.length(); i++) {
            char c = mask.charAt(i);
            boolean wildcard = c == '.' || c == '?' || c == '*';
            if (!wildcard && (!Character.isJavaIdentifierPart(c) || Character.isIdentifierIgnorable(c))) {
                return false;
            }
        }
        return true;
    }

    /**
     * Reads the masks of all resources {@value #RESOURCE} which the class loader finds.
     *
     * @param loader class loader
     * @return masks, {@link #NONE} if there are no resources
     * @throws UncheckedIOException if a resource cannot be read
     * @throws IllegalArgumentException if a mask is invalid
     */
    public static ClassMasks read(ClassLoader loader) {
        List<String> masks = new ArrayList<>();
        try {
            Enumeration<URL> resources = loader.getResources(RESOURCE);
            while (resources.hasMoreElements()) {
                masks.addAll(parse(resources.nextElement()));
            }
        }
        catch (IOException e) {
            throw new UncheckedIOException(String.format("Cannot read %s.", RESOURCE), e);
        }
        return masks.isEmpty() ? NONE : of(masks);
    }

    /**
     * Reads the masks of a resource.
     *
     * @param resource resource
     * @return masks, without comments and empty lines
     * @throws IOException if the resource cannot be read
     */
    public static List<String> parse(URL resource) throws IOException {
        List<String> masks = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(ClassFiles.open(resource),
            StandardCharsets.UTF_8))) {
            boolean first = true;
            for (String line; (line = reader.readLine()) != null; first = false) {
                if (first && line.startsWith(BYTE_ORDER_MARK)) {
                    // written by an editor which marks UTF-8
                    line = line.substring(1);
                }
                int comment = line.indexOf('#');
                String mask = (comment >= 0 ? line.substring(0, comment) : line).trim();
                if (!mask.isEmpty()) {
                    masks.add(mask);
                }
            }
        }
        return masks;
    }

    /**
     * Tells whether the name matches some mask and no exclusion.
     *
     * @param className binary class name
     * @return {@code true} if the name matches
     */
    public boolean matches(String className) {
        return includes.stream().anyMatch(pattern -> pattern.matcher(className).matches())
            && excludes.stream().noneMatch(pattern -> pattern.matcher(className).matches());
    }

}
