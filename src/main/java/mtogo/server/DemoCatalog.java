package mtogo.server;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import mtogo.feature.user.domain.SeededUser;

/**
 * The fixed part of the demo data: the new restaurants with their menus, the
 * demo users and the delivery addresses. Demo phone numbers continue the
 * {@code +45000000xx} series of the seeded users, which no Danish subscriber
 * can have.
 */
final class DemoCatalog
{
    static final String KEBAB = "MTOGO Kebab";
    static final String BAKERY = "MTOGO Bakery";
    static final String CUSTOMER_EMAIL = "customer@mtogo.example";
    static final String AGENT_EMAIL = "agent@mtogo.example";

    // The frontend has menu images for these two paths only.
    private static final List<String> IMAGE_URLS = List.of("/images/restaurant/menu/restaurant-1-item-1.jpg",
            "/images/restaurant/menu/restaurant-2-item-1.jpg");

    static final List<DemoRestaurant> RESTAURANTS = List.of(
            new DemoRestaurant("MTOGO Pizza", "pizza@mtogo.example", 5, OrderHistory.ONGOING, true,
                    List.of(item("Margherita", "Tomatsauce, mozzarella og frisk basilikum", "79.00"),
                            item("Pepperoni", "Tomatsauce, mozzarella og pepperoni", "89.00"),
                            item("Hawaii", "Tomatsauce, mozzarella, skinke og ananas", "89.00"),
                            item("Quattro formaggi", "Fire slags ost på hvid bund", "99.00"),
                            item("Calzone", "Indbagt pizza med skinke, champignon og ost", "95.00"),
                            item("Pizza med kebab", "Tomatsauce, mozzarella, kebab og dressing", "99.00"),
                            item("Hvidløgsbrød", "Ovnbagt brød med hvidløgssmør", "35.00"),
                            item("Tiramisu", "Hjemmelavet italiensk dessert", "45.00"))),
            new DemoRestaurant("MTOGO Sushi", "sushi@mtogo.example", 3, OrderHistory.ONGOING, false,
                    List.of(item("Laksenigiri", "8 stk. nigiri med laks", "109.00"),
                            item("Maki mix", "12 stk. maki med laks, tun og agurk", "129.00"),
                            item("California roll", "8 stk. med krabbe, avocado og agurk", "99.00"),
                            item("Sashimi", "10 stk. laks og tun uden ris", "149.00"),
                            item("Edamame", "Dampede sojabønner med havsalt", "39.00"),
                            item("Misosuppe", "Med tofu og tang", "35.00"),
                            item("Sushimenu til to", "40 stk. blandet sushi", "299.00"))),
            new DemoRestaurant("MTOGO Burger", "burger@mtogo.example", 4, OrderHistory.ONGOING, false,
                    List.of(item("Klassisk burger", "Oksebøf, salat, tomat og burgerdressing", "95.00"),
                            item("Cheeseburger", "Oksebøf med cheddar og syltede agurker", "105.00"),
                            item("Baconburger", "Oksebøf med sprød bacon og cheddar", "115.00"),
                            item("Kyllingeburger", "Sprød kylling med coleslaw", "99.00"),
                            item("Veggieburger", "Bøf af kikærter og grøntsager", "95.00"),
                            item("Pommes frites", "Med havsalt og mayonnaise", "35.00"),
                            item("Milkshake", "Vanilje, jordbær eller chokolade", "45.00"))),
            new DemoRestaurant("MTOGO Thai", "thai@mtogo.example", 3, OrderHistory.ONGOING, false,
                    List.of(item("Pad thai med kylling", "Risnudler med kylling, æg og peanuts", "119.00"),
                            item("Grøn karry", "Grøn karry med kylling og jasminris", "125.00"),
                            item("Rød karry med oksekød", "Rød karry med oksekød og jasminris", "129.00"),
                            item("Tom kha gai", "Kokossuppe med kylling og citrongræs", "89.00"),
                            item("Forårsruller", "4 stk. med sød chilisauce", "55.00"),
                            item("Mangosalat", "Frisk mango med chili og lime", "69.00"))),
            new DemoRestaurant("MTOGO Indian", "indian@mtogo.example", 3, OrderHistory.ONGOING, false,
                    List.of(item("Butter chicken", "Kylling i cremet tomatsauce med ris", "129.00"),
                            item("Lam rogan josh", "Langtidsstegt lam i krydret sauce med ris", "139.00"),
                            item("Chana masala", "Kikærter i krydret tomatsauce med ris", "109.00"),
                            item("Kylling tikka masala", "Grillet kylling i masalasauce med ris", "129.00"),
                            item("Naanbrød", "Bagt i tandoor med hvidløg", "25.00"),
                            item("Samosa", "2 stk. med kartoffel og ærter", "49.00"),
                            item("Mango lassi", "Yoghurtdrik med mango", "39.00"))),
            new DemoRestaurant("MTOGO Mexican", "mexican@mtogo.example", 2, OrderHistory.ONGOING, false,
                    List.of(item("Tacos med oksekød", "3 stk. med salsa og koriander", "99.00"),
                            item("Burrito med kylling", "Med ris, bønner, ost og salsa", "109.00"),
                            item("Nachos med ost", "Med jalapeños, salsa og creme fraiche", "79.00"),
                            item("Quesadilla", "Tortilla med ost og grøntsager", "89.00"),
                            item("Guacamole og chips", "Hjemmelavet guacamole med tortillachips", "59.00"),
                            item("Churros", "Med kanelsukker og chokoladesauce", "45.00"))),
            new DemoRestaurant("MTOGO Salad", "salad@mtogo.example", 0, OrderHistory.NONE, false,
                    List.of(item("Kyllingesalat", "Grillet kylling, spinat og bagte tomater", "89.00"),
                            item("Caesarsalat", "Romainesalat, parmesan, croutoner og kylling", "95.00"),
                            item("Falafelsalat", "Falafler, hummus og bulgur", "85.00"),
                            item("Tunsalat", "Tun, æg, kartofler og bønner", "89.00"),
                            item("Quinoasalat", "Quinoa, feta, granatæble og mynte", "85.00"))),
            new DemoRestaurant("MTOGO Café", "cafe@mtogo.example", 2, OrderHistory.ENDED, false,
                    List.of(item("Cappuccino", "Dobbelt espresso med skummet mælk", "39.00"),
                            item("Caffe latte", "Espresso med varm mælk", "42.00"),
                            item("Kanelsnegl", "Friskbagt med glasur", "32.00"),
                            item("Sandwich med kylling", "Surdejsbrød med kylling og pesto", "79.00"),
                            item("Brunchtallerken", "Æg, bacon, yoghurt, brød og frugt", "129.00"),
                            item("Gulerodskage", "Med flødeostcreme", "45.00"))));

    static final List<SeededUser> CUSTOMERS = customers(6,
            List.of(new DemoCustomer("Anne", "Jensen", "2200", "København N"),
                    new DemoCustomer("Mikkel", "Nielsen", "2100", "København Ø"),
                    new DemoCustomer("Sofie", "Hansen", "2300", "København S"),
                    new DemoCustomer("Frederik", "Pedersen", "2000", "Frederiksberg"),
                    new DemoCustomer("Ida", "Andersen", "1620", "København V"),
                    new DemoCustomer("Lucas", "Christensen", "2500", "Valby"),
                    new DemoCustomer("Emma", "Larsen", "2400", "København NV"),
                    new DemoCustomer("Oliver", "Sørensen", "2450", "København SV"),
                    new DemoCustomer("Freja", "Rasmussen", "2720", "Vanløse"),
                    new DemoCustomer("William", "Jørgensen", "2700", "Brønshøj"),
                    new DemoCustomer("Clara", "Petersen", "2900", "Hellerup"),
                    new DemoCustomer("Noah", "Madsen", "2800", "Kongens Lyngby"),
                    new DemoCustomer("Ella", "Kristensen", "2860", "Søborg"),
                    new DemoCustomer("Victor", "Olsen", "2610", "Rødovre"),
                    new DemoCustomer("Alma", "Thomsen", "2650", "Hvidovre"),
                    new DemoCustomer("Emil", "Christiansen", "2770", "Kastrup"),
                    new DemoCustomer("Karla", "Poulsen", "1050", "København K"),
                    new DemoCustomer("Magnus", "Johansen", "2200", "København N"),
                    new DemoCustomer("Agnes", "Møller", "2100", "København Ø"),
                    new DemoCustomer("Carl", "Mortensen", "2300", "København S"),
                    new DemoCustomer("Lærke", "Knudsen", "2000", "Frederiksberg"),
                    new DemoCustomer("Malthe", "Jakobsen", "1620", "København V"),
                    new DemoCustomer("Asta", "Jacobsen", "2500", "Valby"),
                    new DemoCustomer("Elias", "Mikkelsen", "2400", "København NV")));

    static final List<SeededUser> DELIVERY_AGENTS = deliveryAgents(30,
            List.of(new DemoDeliveryAgent("Jonas", "Lund"), new DemoDeliveryAgent("Maja", "Berg"),
                    new DemoDeliveryAgent("Oscar", "Holm"), new DemoDeliveryAgent("Nora", "Dahl"),
                    new DemoDeliveryAgent("Anton", "Vestergaard"), new DemoDeliveryAgent("Liva", "Bach"),
                    new DemoDeliveryAgent("Johan", "Lauridsen")));

    record PostalArea(String code, String city, List<String> streets)
    {
    }

    static final List<PostalArea> POSTAL_AREAS = List.of(
            new PostalArea("1050", "København K", List.of("Kongens Nytorv", "Bredgade", "Store Kongensgade")),
            new PostalArea("1620", "København V", List.of("Vesterbrogade", "Istedgade", "Enghavevej")),
            new PostalArea("2000", "Frederiksberg", List.of("Gammel Kongevej", "Falkoner Allé", "Godthåbsvej")),
            new PostalArea("2100", "København Ø", List.of("Østerbrogade", "Nordre Frihavnsgade", "Strandboulevarden")),
            new PostalArea("2200", "København N", List.of("Nørrebrogade", "Jagtvej", "Tagensvej")),
            new PostalArea("2300", "København S", List.of("Amagerbrogade", "Englandsvej", "Holmbladsgade")),
            new PostalArea("2400", "København NV", List.of("Frederikssundsvej", "Rentemestervej", "Tomsgårdsvej")),
            new PostalArea("2450", "København SV", List.of("Sydhavnsgade", "Mozarts Plads", "Borgbjergsvej")),
            new PostalArea("2500", "Valby", List.of("Valby Langgade", "Toftegårds Allé", "Gammel Køge Landevej")),
            new PostalArea("2720", "Vanløse", List.of("Jernbane Allé", "Ålekistevej", "Linde Allé")),
            new PostalArea("2900", "Hellerup", List.of("Strandvejen", "Hellerupvej", "Bernstorffsvej")),
            new PostalArea("2800", "Kongens Lyngby", List.of("Lyngby Hovedgade", "Jernbanevej", "Klampenborgvej")));

    private DemoCatalog()
    {
    }

    static List<String> restaurantNames()
    {
        return RESTAURANTS.stream().map(DemoRestaurant::name).toList();
    }

    static List<SeededUser> restaurantManagers()
    {
        List<SeededUser> managers = new ArrayList<>();
        for (int i = 0; i < RESTAURANTS.size(); i++)
        {
            DemoRestaurant restaurant = RESTAURANTS.get(i);
            String lastName = restaurant.name().substring("MTOGO ".length());
            managers.add(SeededUser.restaurant("MTOGO", lastName, restaurant.managerEmail(), phoneNumber(37 + i),
                    restaurant.name()));
        }
        return managers;
    }

    static String imageUrl(int itemIndex)
    {
        return IMAGE_URLS.get(itemIndex % IMAGE_URLS.size());
    }

    /**
     * When a new restaurant gets demo orders: over the whole order history, never,
     * or until a while ago, after which it doesn't accept orders.
     */
    enum OrderHistory
    {
        ONGOING, NONE, ENDED
    }

    record DemoMenuItem(String name, String description, BigDecimal price)
    {
    }

    /**
     * A new restaurant. Its popularity weighs how often it is picked for an order.
     */
    record DemoRestaurant(String name, String managerEmail, int popularity, OrderHistory orderHistory,
            boolean hasOwnScale, List<DemoMenuItem> items)
    {
        boolean isAcceptingOrders()
        {
            return orderHistory != OrderHistory.ENDED;
        }
    }

    private static DemoMenuItem item(String name, String description, String price)
    {
        return new DemoMenuItem(name, description, new BigDecimal(price));
    }

    private static List<SeededUser> customers(int firstPhoneNumber, List<DemoCustomer> customers)
    {
        List<SeededUser> users = new ArrayList<>();
        for (int i = 0; i < customers.size(); i++)
        {
            DemoCustomer customer = customers.get(i);
            users.add(SeededUser.customer(customer.firstName(), customer.lastName(), numberedEmail("customer", i),
                    phoneNumber(firstPhoneNumber + i), customer.postalCode(), customer.city()));
        }
        return List.copyOf(users);
    }

    private static List<SeededUser> deliveryAgents(int firstPhoneNumber, List<DemoDeliveryAgent> deliveryAgents)
    {
        List<SeededUser> users = new ArrayList<>();
        for (int i = 0; i < deliveryAgents.size(); i++)
        {
            DemoDeliveryAgent deliveryAgent = deliveryAgents.get(i);
            users.add(SeededUser.deliveryAgent(deliveryAgent.firstName(), deliveryAgent.lastName(),
                    numberedEmail("agent", i), phoneNumber(firstPhoneNumber + i)));
        }
        return List.copyOf(users);
    }

    // The seeded user of the role keeps its email, and the demo users are numbered
    // from 2 after it: customer2@mtogo.example, customer3@mtogo.example and on.
    private static String numberedEmail(String emailPrefix, int index)
    {
        return emailPrefix + (index + 2) + "@mtogo.example";
    }

    private record DemoCustomer(String firstName, String lastName, String postalCode, String city)
    {
    }

    private record DemoDeliveryAgent(String firstName, String lastName)
    {
    }

    private static String phoneNumber(int number)
    {
        return "+45000000%02d".formatted(number);
    }
}
