/*
 * Copyright 2021 - 2026 Acosix GmbH
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package de.acosix.alfresco.transform.libreoffice;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import de.acosix.alfresco.transform.base.Context;

/**
 * Resolves the LibreOffice user profile template directory used by JodConverter.
 * <p>
 * When {@code libreoffice.templateProfileDir} is {@code acosix_default} (or blank), the hardened
 * {@code registrymodifications.xcu} from the classpath is extracted into a temporary directory.
 * Otherwise the configured filesystem path is used as-is.
 *
 * @author Acosix GmbH
 */
public final class ProfileTemplate
{

    private static final Logger LOGGER = LoggerFactory.getLogger(ProfileTemplate.class);

    public static final String DEFAULT_MARKER = "acosix_default";

    private static final String CLASSPATH_XCU = "templateProfileDir/user/registrymodifications.xcu";

    private ProfileTemplate()
    {
        // NO-OP
    }

    /**
     * Resolves the effective template profile directory.
     *
     * @param context
     *     application context
     * @param configuredValue
     *     configured {@code libreoffice.templateProfileDir} value
     * @return path to a directory containing a {@code user/} subdirectory, or {@code null} if none
     */
    public static Path resolve(final Context context, final String configuredValue)
    {
        Objects.requireNonNull(context, "context");

        if (configuredValue == null || configuredValue.isBlank() || DEFAULT_MARKER.equalsIgnoreCase(configuredValue.trim()))
        {
            return extractDefaultTemplate(context);
        }

        final Path path = Path.of(configuredValue.trim());
        if (!Files.isDirectory(path))
        {
            throw new IllegalStateException("libreoffice.templateProfileDir does not exist or is not a directory: " + path);
        }
        if (!Files.isDirectory(path.resolve("user")))
        {
            throw new IllegalStateException("libreoffice.templateProfileDir must contain a user/ subdirectory: " + path);
        }
        LOGGER.info("Using configured LibreOffice template profile directory {}", path);
        return path;
    }

    private static Path extractDefaultTemplate(final Context context)
    {
        try
        {
            final Path root = context.createTempFileSubDirectory("libreoffice-template-profile");
            final Path userDir = root.resolve("user");
            Files.createDirectories(userDir);

            try (InputStream in = ProfileTemplate.class.getClassLoader().getResourceAsStream(CLASSPATH_XCU))
            {
                if (in == null)
                {
                    throw new IllegalStateException("Classpath resource " + CLASSPATH_XCU + " is missing");
                }
                try (OutputStream out = Files.newOutputStream(userDir.resolve("registrymodifications.xcu")))
                {
                    in.transferTo(out);
                }
            }

            LOGGER.info("Extracted default hardened LibreOffice template profile to {}", root);
            return root;
        }
        catch (final IOException e)
        {
            throw new IllegalStateException("Failed to extract default LibreOffice template profile", e);
        }
    }
}
