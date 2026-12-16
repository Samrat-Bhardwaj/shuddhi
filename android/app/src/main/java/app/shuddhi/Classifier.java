package app.shuddhi;

import android.graphics.Bitmap;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.label.ImageLabel;
import com.google.mlkit.vision.label.ImageLabeler;
import com.google.mlkit.vision.label.ImageLabeling;
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Sorts one photo into People / Food / Nature / Animals / Other.
 * Uses a small image-labelling model bundled inside the APK.
 * Runs entirely on the phone; the app has no internet permission.
 */
final class Classifier {

    private static final Map<String, String> LABEL_TO_CAT = new HashMap<>();

    private static void map(String cat, String... labels) {
        for (String l : labels) LABEL_TO_CAT.put(l.toLowerCase(), cat);
    }

    static {
        map("People", "Selfie", "Smile", "Beard", "Moustache", "Team", "Crowd", "Bride", "Groom",
                "Eyelash", "Lipstick", "Hair", "Skin", "Mouth", "Ear", "Model", "Sunglasses", "Glasses",
                "Goggles", "Outerwear", "Jacket", "Jeans", "Hat", "Cap", "Necklace", "Earrings", "Tattoo", "Muscle", "Baby", "Child", "Person", "Dude",
                "Party", "Dance", "Wedding", "Graduation");
        map("Food", "Food", "Cuisine", "Dish", "Fast food", "Meal", "Bread", "Cake", "Cookie", "Pizza",
                "Sushi", "Bento", "Cheeseburger", "Hamburger", "Hot dog", "Fruit", "Vegetable", "Dessert",
                "Ice cream", "Chocolate", "Candy", "Noodle", "Pasta", "Juice", "Coffee", "Tea", "Wine",
                "Beer", "Cocktail", "Drink", "Soup", "Salad", "Pie", "Doughnut", "Pancake", "Egg", "Meat",
                "Rice", "Curry", "Pho", "Taco", "Burrito", "Sandwich", "Snack", "Tableware", "Cutlery");
        map("Nature", "Sky", "Cloud", "Mountain", "Hill", "Beach", "Sea", "Ocean", "Lake", "River",
                "Waterfall", "Forest", "Jungle", "Tree", "Plant", "Flower", "Garden", "Leaf", "Grass",
                "Sunset", "Sunrise", "Desert", "Rainbow", "Snow", "Iceberg", "Glacier", "Volcano",
                "Rock", "Cliff", "Canyon", "Field", "Park", "Lightning", "Storm", "Moon", "Star",
                "Wave", "Surfing", "Petal", "Moss", "Vegetation", "Landscape", "Nature");
        map("Animals", "Dog", "Cat", "Bird", "Pet", "Horse", "Cattle", "Cow", "Butterfly", "Insect",
                "Fish", "Bear", "Monkey", "Duck", "Penguin", "Shark", "Turtle", "Lion", "Tiger", "Elephant",
                "Bull", "Sheep", "Pig", "Rabbit", "Squirrel", "Deer", "Goat", "Camel", "Dinosaur",
                "Spider", "Bee", "Crab", "Jellyfish", "Animal", "Wildlife", "Fur", "Zoo", "Aquarium", "Reptile");
    }

    private final ImageLabeler labeler = ImageLabeling.getClient(
            new ImageLabelerOptions.Builder().setConfidenceThreshold(0.5f).build());

    String classify(Bitmap bmp) throws Exception {
        List<ImageLabel> labels = Tasks.await(labeler.process(InputImage.fromBitmap(bmp, 0)));
        // score = strongest matching label + small bonus for each extra matching label
        Map<String, Float> max = new HashMap<>();
        Map<String, Integer> count = new HashMap<>();
        for (ImageLabel l : labels) {
            String cat = LABEL_TO_CAT.get(l.getText().toLowerCase());
            if (cat == null) continue;
            max.merge(cat, l.getConfidence(), Math::max);
            count.merge(cat, 1, Integer::sum);
        }
        String best = "Other";
        float bestScore = 0.55f;
        for (Map.Entry<String, Float> e : max.entrySet()) {
            String cat = e.getKey();
            float score = e.getValue() + 0.1f * (count.get(cat) - 1);
            if (!"Nature".equals(cat)) score += 0.2f; // the subject matters more than the scenery
            if (score > bestScore) { best = cat; bestScore = score; }
        }
        return best;
    }

    void close() { labeler.close(); }
}
