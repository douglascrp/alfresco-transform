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
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import org.jodconverter.core.document.DocumentFamily;
import org.jodconverter.core.document.DocumentFormat;
import org.junit.BeforeClass;
import org.junit.Test;

import de.acosix.alfresco.transform.base.RequestConstants;
import de.acosix.alfresco.transform.base.TransformationException;

/**
 * @author Acosix GmbH
 */
public class FilterOptionsMapperTest
{

    private static DocumentFormat pdf;

    private static DocumentFormat png;

    private static DocumentFormat csv;

    @BeforeClass
    public static void setUpClass()
    {
        final MimetypeFormatRegistry registry = MimetypeFormatRegistry.createDefault();
        pdf = registry.requireByMimetype("application/pdf");
        png = registry.requireByMimetype("image/png");
        csv = registry.requireByMimetype("text/csv");
    }

    @Test
    public void mapsPdfaAndPageLimit()
    {
        final Map<String, String> options = new HashMap<>();
        options.put("pdfa", "true");
        options.put("pageLimit", "3");

        final Map<String, Object> store = FilterOptionsMapper.buildStoreProperties(pdf, DocumentFamily.TEXT, "application/msword",
                "application/pdf", options);

        assertEquals(1, store.get("SelectPdfVersion"));
        assertEquals("1-3", store.get("PageRange"));
    }

    @Test
    public void producesRegularPdfByDefault()
    {
        final Map<String, Object> store = FilterOptionsMapper.buildStoreProperties(pdf, DocumentFamily.TEXT, "application/msword",
                "application/pdf", new HashMap<>());

        assertNull(store.get("SelectPdfVersion"));
    }

    @Test
    public void mapsImageResize()
    {
        final Map<String, String> options = new HashMap<>();
        options.put("resizeWidth", "200");
        options.put("resizeHeight", "100");

        final Map<String, Object> store = FilterOptionsMapper.buildStoreProperties(png, DocumentFamily.TEXT, "application/msword",
                "image/png", options);

        assertEquals(200, store.get("PixelWidth"));
        assertEquals(100, store.get("PixelHeight"));
    }

    @Test
    public void mapsCsvDelimiterDefaults()
    {
        final Map<String, Object> load = FilterOptionsMapper.buildLoadProperties(csv, "text/csv", Collections.emptyMap());
        assertTrue(String.valueOf(load.get("FilterOptions")).startsWith("44,"));

        final Map<String, Object> loadTsv = FilterOptionsMapper.buildLoadProperties(csv, "text/tab-separated-values",
                Collections.emptyMap());
        assertTrue(String.valueOf(loadTsv.get("FilterOptions")).startsWith("9,"));
    }

    @Test
    public void mapsSourceEncoding()
    {
        final Map<String, String> options = new HashMap<>();
        options.put(RequestConstants.SOURCE_ENCODING, "ISO-8859-1");
        final Map<String, Object> load = FilterOptionsMapper.buildLoadProperties(csv, "text/plain", options);
        assertEquals("ISO-8859-1", load.get("CharsetName"));
    }

    @Test(expected = TransformationException.class)
    public void rejectsInvalidPageLimit()
    {
        final Map<String, String> options = Collections.singletonMap("pageLimit", "abc");
        FilterOptionsMapper.buildStoreProperties(pdf, DocumentFamily.TEXT, "application/msword", "application/pdf", options);
    }

    @Test(expected = TransformationException.class)
    public void rejectsMultiCharCsvDelimiter()
    {
        final Map<String, String> options = Collections.singletonMap("csvDelimiter", ";;");
        FilterOptionsMapper.buildLoadProperties(csv, "text/csv", options);
    }
}
