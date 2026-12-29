USE hostel_food_management;
SET time_zone = '+05:30';
-- Lead times are minutes before the meal. Preserve administrator edits on reruns.
INSERT INTO meal_types (meal_name, default_start, default_end, selection_lead_minutes)
VALUES ('Breakfast','07:30:00','09:00:00',600),
       ('Lunch','12:30:00','14:00:00',180),
       ('Dinner','19:30:00','21:00:00',180)
ON DUPLICATE KEY UPDATE meal_name = meal_types.meal_name;
