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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.jodconverter.core.document.DocumentFormat;
import org.junit.BeforeClass;
import org.junit.Test;

/**
 * @author Acosix GmbH
 */
public class MimetypeFormatRegistryTest
{

    private static MimetypeFormatRegistry registry;

    @BeforeClass
    public static void setUpClass()
    {
        registry = MimetypeFormatRegistry.createDefault();
    }

    @Test
    public void resolvesCoreOfficeMimetypes()
    {
        assertNotNull(registry.getFormatByMediaType("application/msword"));
        assertNotNull(registry.getFormatByMediaType("application/vnd.openxmlformats-officedocument.wordprocessingml.document"));
        assertNotNull(registry.getFormatByMediaType("application/vnd.oasis.opendocument.text"));
        assertNotNull(registry.getFormatByMediaType("application/vnd.ms-excel"));
        assertNotNull(registry.getFormatByMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"));
        assertNotNull(registry.getFormatByMediaType("application/vnd.oasis.opendocument.spreadsheet"));
        assertNotNull(registry.getFormatByMediaType("application/vnd.ms-powerpoint"));
        assertNotNull(registry.getFormatByMediaType("application/vnd.openxmlformats-officedocument.presentationml.presentation"));
        assertNotNull(registry.getFormatByMediaType("application/vnd.oasis.opendocument.presentation"));
        assertNotNull(registry.getFormatByMediaType("application/pdf"));
    }

    @Test
    public void resolvesAlfrescoAliases()
    {
        final DocumentFormat rtf = registry.requireByMimetype("application/rtf");
        assertEquals("rtf", rtf.getExtension());

        assertNotNull(registry.requireByMimetype("application/vnd.ms-word.document.macroenabled.12"));
        assertNotNull(registry.requireByMimetype("application/vnd.ms-excel.sheet.macroenabled.12"));
        assertNotNull(registry.requireByMimetype("application/vnd.visio"));
        assertNotNull(registry.requireByMimetype("application/vnd.visio2013"));
        assertNotNull(registry.requireByMimetype("application/vnd.openxmlformats-officedocument.presentationml.slide"));
        assertNotNull(registry.requireByMimetype("text/xml"));
        assertNotNull(registry.requireByMimetype("application/dita+xml"));
    }

    @Test
    public void resolvesImageExportFormats()
    {
        final DocumentFormat png = registry.requireByMimetype("image/png");
        final DocumentFormat jpeg = registry.requireByMimetype("image/jpeg");
        assertTrue(png.getStoreProperties() != null && !png.getStoreProperties().isEmpty());
        assertTrue(jpeg.getStoreProperties() != null && !jpeg.getStoreProperties().isEmpty());
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsUnknownMimetype()
    {
        registry.requireByMimetype("application/x-unknown-format");
    }
}
