-- Fixtures for the new modules (customer/catalog services off): run on printflow_order.
INSERT INTO quotes(id,customer_id,status,valid_until,total_amount,currency,created_at,updated_at) VALUES
 ('00000000-0000-0000-0000-0000000000a1','00000000-0000-0000-0000-0000000000c1','SENT',current_date+30,480.00,'MAD',now(),now());
INSERT INTO quote_lines(id,quote_id,product_id,product_variant_id,description,quantity,unit_price,created_at,updated_at) VALUES
 (gen_random_uuid(),'00000000-0000-0000-0000-0000000000a1','00000000-0000-0000-0000-0000000000b1','00000000-0000-0000-0000-0000000000b2','T-shirt coton 180g Blanc M',12,40.00,now(),now());
INSERT INTO sales_orders(id,order_number,customer_id,status,total_amount,required_date,created_at,updated_at,version) VALUES
 ('00000000-0000-0000-0000-0000000000d1','T-0001','00000000-0000-0000-0000-0000000000c1','CONFIRMED',1150.00,current_date+10,now(),now(),0),
 ('00000000-0000-0000-0000-0000000000d2','T-0002','00000000-0000-0000-0000-0000000000c1','CONFIRMED',360.00,current_date+14,now(),now(),0);
INSERT INTO order_items(id,order_id,product_id,product_variant_id,description,quantity,unit_price,created_at,updated_at) VALUES
 (gen_random_uuid(),'00000000-0000-0000-0000-0000000000d1','00000000-0000-0000-0000-0000000000b1','00000000-0000-0000-0000-0000000000b2','Hoodie 320g Noir L',5,150.00,now(),now()),
 (gen_random_uuid(),'00000000-0000-0000-0000-0000000000d1','00000000-0000-0000-0000-0000000000b1','00000000-0000-0000-0000-0000000000b3','T-shirt coton 180g Blanc M',20,20.00,now(),now()),
 (gen_random_uuid(),'00000000-0000-0000-0000-0000000000d2','00000000-0000-0000-0000-0000000000b1','00000000-0000-0000-0000-0000000000b3','Polo piquet 220g Marine L',6,60.00,now(),now());
