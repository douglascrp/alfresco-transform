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

import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

import org.jodconverter.core.office.OfficeManager;
import org.jodconverter.local.office.LocalOfficeManager;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

import de.acosix.alfresco.transform.base.Context;
import de.acosix.alfresco.transform.base.TransformationLog;
import de.acosix.alfresco.transform.base.impl.ContextImpl;
import de.acosix.alfresco.transform.base.impl.LocalTransformationLog;

/**
 * Integration tests that require a local LibreOffice installation.
 * <p>
 * Skipped automatically when {@code libreoffice.officeHome} (system property / env
 * {@code LIBREOFFICE_HOME} / default {@code /opt/libreoffice} or {@code /usr/lib/libreoffice}) is missing.
 *
 * @author Acosix GmbH
 */
@RunWith(Parameterized.class)
public class LibreOfficeTransformerIT
{

    private static OfficeManager officeManager;

    private static MimetypeFormatRegistry formatRegistry;

    private static Context context;

    private static TransformationLog transformationLog;

    private final String sampleResource;

    private final String sourceMimetype;

    private final String targetMimetype;

    private final String transformerName;

    public LibreOfficeTransformerIT(final String sampleResource, final String sourceMimetype, final String targetMimetype,
            final String transformerName)
    {
        this.sampleResource = sampleResource;
        this.sourceMimetype = sourceMimetype;
        this.targetMimetype = targetMimetype;
        this.transformerName = transformerName;
    }

    @Parameters(name = "{0} -> {2}")
    public static Collection<Object[]> data()
    {
        return Arrays.asList(new Object[][] {
            { "samples/quick.docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "application/pdf",
                    "LibreOfficeDocument" },
            { "samples/quick.odt", "application/vnd.oasis.opendocument.text", "application/pdf", "LibreOfficeDocument" },
            { "samples/quick.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/pdf",
                    "LibreOfficeSpreadsheet" },
            { "samples/quick.ods", "application/vnd.oasis.opendocument.spreadsheet", "application/pdf", "LibreOfficeSpreadsheet" },
            { "samples/quick.pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation", "application/pdf",
                    "LibreOfficePresentation" },
            { "samples/quick.odp", "application/vnd.oasis.opendocument.presentation", "application/pdf", "LibreOfficePresentation" },
            { "samples/quick.txt", "text/plain", "application/pdf", "LibreOfficeDocument" },
            { "samples/quick.docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "image/png",
                    "LibreOfficeDocument" },
        });
    }

    @BeforeClass
    public static void startOffice() throws Exception
    {
        final String officeHome = resolveOfficeHome();
        assumeTrue("LibreOffice not installed at " + officeHome, officeHome != null && Files.isDirectory(Path.of(officeHome)));

        System.setProperty("libreoffice.officeHome", officeHome);
        System.setProperty("libreoffice.portNumbers", "8100");
        System.setProperty("libreoffice.maxTasksPerProcess", "50");
        System.setProperty("libreoffice.taskExecutionTimeout", "120000");
        System.setProperty("libreoffice.taskQueueTimeout", "30000");
        System.setProperty("libreoffice.locale", "en-US");

        context = new ContextImpl();
        transformationLog = new LocalTransformationLog(context);
        formatRegistry = MimetypeFormatRegistry.createDefault();

        officeManager = LocalOfficeManager.builder() //
                .officeHome(officeHome) //
                .portNumbers(8100) //
                .maxTasksPerProcess(50) //
                .taskExecutionTimeout(120000L) //
                .taskQueueTimeout(30000L) //
                .build();
        officeManager.start();
    }

    @AfterClass
    public static void stopOffice() throws Exception
    {
        if (officeManager != null && officeManager.isRunning())
        {
            officeManager.stop();
        }
    }

    @Test
    public void convertsSample() throws Exception
    {
        final Path source = Files.createTempFile("lo-it-source-", ".bin");
        final Path target = Files.createTempFile("lo-it-target-", ".bin");
        try (InputStream in = LibreOfficeTransformerIT.class.getClassLoader().getResourceAsStream(this.sampleResource))
        {
            assumeTrue("Missing sample " + this.sampleResource, in != null);
            Files.copy(in, source, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }

        final LibreOfficeTransformer transformer = new LibreOfficeTransformer(this.transformerName, context, transformationLog,
                officeManager, formatRegistry);

        final Map<String, String> options = new HashMap<>();
        options.put("pdfa", "true");
        if (this.targetMimetype.startsWith("image/"))
        {
            options.put("resizeWidth", "320");
            options.put("resizeHeight", "240");
        }

        final TransformationLog.MutableEntry entry = transformationLog.startNewEntry();
        try
        {
            entry.recordSelectedTransformer(this.transformerName);
            transformer.transform(source, this.sourceMimetype, target, this.targetMimetype, 120000L, options);
            assertTrue("Expected non-empty output for " + this.sampleResource + " -> " + this.targetMimetype, Files.size(target) > 0);
        }
        finally
        {
            transformationLog.closeCurrentEntry();
        }
    }

    private static String resolveOfficeHome()
    {
        final String fromProp = System.getProperty("libreoffice.officeHome");
        if (fromProp != null && !fromProp.isBlank())
        {
            return fromProp;
        }
        final String fromEnv = System.getenv("LIBREOFFICE_HOME");
        if (fromEnv != null && !fromEnv.isBlank())
        {
            return fromEnv;
        }
        for (final String candidate : new String[] { "/opt/libreoffice", "/usr/lib/libreoffice", "/usr/lib64/libreoffice" })
        {
            if (Files.isDirectory(Path.of(candidate)))
            {
                return candidate;
            }
        }
        return null;
    }
}
