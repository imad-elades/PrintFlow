ALTER TABLE materials ADD COLUMN barcode varchar(128);
ALTER TABLE materials ADD CONSTRAINT uk_materials_barcode UNIQUE (barcode);
