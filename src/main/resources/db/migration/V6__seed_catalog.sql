-- Starter catalog so the API has something to show right after `docker compose up`.
-- Slugs follow the same rule as the code (Slugs.fromName): lowercase, non-alphanumerics become "-".

INSERT INTO categories (name, slug, description, created_at, updated_at)
VALUES ('CPU', 'cpu', 'Processors', NOW(), NOW()),
       ('GPU', 'gpu', 'Graphics cards', NOW(), NOW()),
       ('Motherboard', 'motherboard', 'Mainboards', NOW(), NOW()),
       ('RAM', 'ram', 'Memory kits', NOW(), NOW()),
       ('PSU', 'psu', 'Power supplies', NOW(), NOW()),
       ('Case', 'case', 'PC cases', NOW(), NOW()),
       ('Storage', 'storage', 'SSDs and hard drives', NOW(), NOW());

INSERT INTO brands (name, slug, created_at, updated_at)
VALUES ('Intel', 'intel', NOW(), NOW()),
       ('AMD', 'amd', NOW(), NOW()),
       ('NVIDIA', 'nvidia', NOW(), NOW()),
       ('ASUS', 'asus', NOW(), NOW()),
       ('MSI', 'msi', NOW(), NOW()),
       ('Gigabyte', 'gigabyte', NOW(), NOW()),
       ('Corsair', 'corsair', NOW(), NOW()),
       ('G.Skill', 'g-skill', NOW(), NOW()),
       ('Kingston', 'kingston', NOW(), NOW()),
       ('Seasonic', 'seasonic', NOW(), NOW()),
       ('NZXT', 'nzxt', NOW(), NOW()),
       ('Samsung', 'samsung', NOW(), NOW()),
       ('Western Digital', 'western-digital', NOW(), NOW());

INSERT INTO products (sku, name, slug, description, price, stock_quantity, category_id, brand_id, specs,
                      active, version, created_at, updated_at)
SELECT v.sku, v.name, v.slug, v.description, v.price, v.stock, c.id, b.id, v.specs::jsonb,
       TRUE, 0, NOW(), NOW()
FROM (VALUES
    ('INTEL-I5-14600K', 'Intel Core i5-14600K', 'intel-core-i5-14600k',
     '14-core desktop processor for gaming and productivity.', 319.99, 25, 'cpu', 'intel',
     '{"socket": "LGA1700", "cores": 14, "threads": 20, "baseClockGHz": 3.5, "boostClockGHz": 5.3, "tdpW": 125}'),
    ('AMD-R7-7800X3D', 'AMD Ryzen 7 7800X3D', 'amd-ryzen-7-7800x3d',
     '8-core gaming processor with 3D V-Cache.', 449.00, 15, 'cpu', 'amd',
     '{"socket": "AM5", "cores": 8, "threads": 16, "baseClockGHz": 4.2, "boostClockGHz": 5.0, "tdpW": 120}'),
    ('AMD-R5-7600', 'AMD Ryzen 5 7600', 'amd-ryzen-5-7600',
     '6-core processor, great value for AM5 builds.', 199.99, 40, 'cpu', 'amd',
     '{"socket": "AM5", "cores": 6, "threads": 12, "baseClockGHz": 3.8, "boostClockGHz": 5.1, "tdpW": 65}'),
    ('ASUS-RTX4070S-DUAL-OC', 'ASUS Dual GeForce RTX 4070 SUPER OC 12GB', 'asus-dual-geforce-rtx-4070-super-oc-12gb',
     'Dual-fan RTX 4070 SUPER for 1440p gaming.', 599.99, 10, 'gpu', 'asus',
     '{"chipset": "GeForce RTX 4070 SUPER", "memoryGB": 12, "memoryType": "GDDR6X", "lengthMm": 267, "recommendedPsuW": 650}'),
    ('MSI-RX7800XT-GAMING', 'MSI Radeon RX 7800 XT Gaming Trio 16G', 'msi-radeon-rx-7800-xt-gaming-trio-16g',
     'Triple-fan RX 7800 XT with 16 GB of memory.', 529.99, 8, 'gpu', 'msi',
     '{"chipset": "Radeon RX 7800 XT", "memoryGB": 16, "memoryType": "GDDR6", "lengthMm": 337, "recommendedPsuW": 750}'),
    ('ASUS-ROG-B650E-F', 'ASUS ROG Strix B650E-F Gaming WiFi', 'asus-rog-strix-b650e-f-gaming-wifi',
     'ATX AM5 motherboard with PCIe 5.0 and Wi-Fi 6E.', 279.99, 12, 'motherboard', 'asus',
     '{"socket": "AM5", "chipset": "B650E", "formFactor": "ATX", "memoryType": "DDR5", "memorySlots": 4}'),
    ('MSI-MAG-Z790-TOMAHAWK', 'MSI MAG Z790 Tomahawk WiFi', 'msi-mag-z790-tomahawk-wifi',
     'ATX LGA1700 motherboard for Intel 12th-14th gen.', 259.99, 9, 'motherboard', 'msi',
     '{"socket": "LGA1700", "chipset": "Z790", "formFactor": "ATX", "memoryType": "DDR5", "memorySlots": 4}'),
    ('CORSAIR-VEN-DDR5-32-6000', 'Corsair Vengeance DDR5 32GB (2x16GB) 6000MHz', 'corsair-vengeance-ddr5-32gb-2x16gb-6000mhz',
     'Dual-channel DDR5 kit.', 104.99, 50, 'ram', 'corsair',
     '{"type": "DDR5", "capacityGB": 32, "modules": 2, "speedMHz": 6000, "casLatency": 36}'),
    ('GSKILL-TZ5-DDR5-32-6000', 'G.Skill Trident Z5 RGB DDR5 32GB (2x16GB) 6000MHz', 'g-skill-trident-z5-rgb-ddr5-32gb-2x16gb-6000mhz',
     'Low-latency DDR5 kit with RGB lighting.', 119.99, 30, 'ram', 'g-skill',
     '{"type": "DDR5", "capacityGB": 32, "modules": 2, "speedMHz": 6000, "casLatency": 30}'),
    ('SEASONIC-FOCUS-GX-750', 'Seasonic Focus GX-750', 'seasonic-focus-gx-750',
     'Fully modular 750 W power supply.', 129.99, 20, 'psu', 'seasonic',
     '{"wattage": 750, "efficiency": "80+ Gold", "modular": "Full"}'),
    ('CORSAIR-RM850E', 'Corsair RM850e', 'corsair-rm850e',
     'Quiet, fully modular 850 W ATX 3.0 power supply.', 134.99, 18, 'psu', 'corsair',
     '{"wattage": 850, "efficiency": "80+ Gold", "modular": "Full"}'),
    ('NZXT-H5-FLOW', 'NZXT H5 Flow', 'nzxt-h5-flow',
     'Compact mid-tower case with high airflow.', 94.99, 14, 'case', 'nzxt',
     '{"formFactor": "Mid Tower", "supportedMotherboards": ["ATX", "Micro-ATX", "Mini-ITX"], "maxGpuLengthMm": 365}'),
    ('SAMSUNG-990PRO-2TB', 'Samsung 990 PRO 2TB', 'samsung-990-pro-2tb',
     'PCIe 4.0 NVMe SSD.', 169.99, 35, 'storage', 'samsung',
     '{"type": "NVMe SSD", "interface": "PCIe 4.0 x4", "capacityGB": 2000, "readMBps": 7450, "writeMBps": 6900}'),
    ('WD-SN850X-1TB', 'WD_BLACK SN850X 1TB', 'wd-black-sn850x-1tb',
     'PCIe 4.0 NVMe SSD for gaming.', 89.99, 0, 'storage', 'western-digital',
     '{"type": "NVMe SSD", "interface": "PCIe 4.0 x4", "capacityGB": 1000, "readMBps": 7300, "writeMBps": 6300}')
) AS v (sku, name, slug, description, price, stock, category_slug, brand_slug, specs)
JOIN categories c ON c.slug = v.category_slug
JOIN brands b ON b.slug = v.brand_slug;
