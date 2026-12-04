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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import de.acosix.alfresco.transform.base.Transformer;
import de.acosix.alfresco.transform.base.impl.TransformerApplication;

/**
 * LibreOffice T-Engine application entry point.
 *
 * @author Acosix GmbH
 */
public class LibreOfficeTransformerApplication extends TransformerApplication
{

    private static final Logger LOGGER = LoggerFactory.getLogger(LibreOfficeTransformerApplication.class);

    private final OfficeManagerLifecycle officeManagerLifecycle;

    public static void main(final String[] args)
    {
        final LibreOfficeTransformerApplication application = new LibreOfficeTransformerApplication();
        application.run();
    }

    public LibreOfficeTransformerApplication()
    {
        super();
        this.officeManagerLifecycle = new OfficeManagerLifecycle(this.context);
        Runtime.getRuntime().addShutdownHook(new Thread(this.officeManagerLifecycle::stop, "libreoffice-office-manager-shutdown"));
    }

    @Override
    protected void setupTransformers()
    {
        this.registry.registerTransformer(this.createTransformer("LibreOfficeDocument"));
        this.registry.registerTransformer(this.createTransformer("LibreOfficeSpreadsheet"));
        this.registry.registerTransformer(this.createTransformer("LibreOfficePresentation"));
        this.registry.registerTransformer(this.createTransformer("LibreOfficeDrawing"));

        LOGGER.info("Registered LibreOffice transformers for document, spreadsheet, presentation and drawing file types (locale={})",
                this.officeManagerLifecycle.getLocale());
    }

    private Transformer createTransformer(final String name)
    {
        return new LibreOfficeTransformer(name, this.context, this.transformationLog, this.officeManagerLifecycle.getOfficeManager(),
                this.officeManagerLifecycle.getFormatRegistry());
    }
}
