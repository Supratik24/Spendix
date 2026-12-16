package com.smartspend.ai.sms

import com.smartspend.ai.data.Category
import com.smartspend.ai.data.TransactionType

/**
 * Picks a category for an SMS or statement line.
 *
 * Keywords match whole words only ("ola" is not found in "cola", "lab" not in "label").
 * A keyword found in the merchant name counts three times as much as one found elsewhere in
 * the message, and longer, more specific keywords beat shorter ones, so "swiggy instamart"
 * is groceries while plain "swiggy" is food, and "amazon prime" is a subscription while
 * "amazon" is shopping. Words marked weak (like "bill") only decide when nothing else does.
 */
object Categorizer {
    /** Name used for payments to a shop's QR code when the SMS doesn't say which shop. */
    const val QR_MERCHANT = "QR payment"

    private class Rule(val category: Category, val strong: List<String>, val weak: List<String> = emptyList())

    private val rules = listOf(
        Rule(Category.GROCERIES,
            listOf("swiggystores", "swiggy stores", "swiggyinstamart", "zeptomarketplace", "zepto marketplace", "kiranapro", "bbnow", "bb now", "natures basket", "otipy", "fraazo", "pluckk", "apna mart", "dealshare", "citymall", "udaan",
                "zepto", "blinkit", "instamart", "swiggy instamart", "bigbasket", "big basket", "bb daily", "bbdaily", "dunzo", "dmart", "avenue supermarts",
                "grofers", "spencers", "spencer s", "jiomart", "country delight", "milkbasket", "kirana", "nature s basket", "more retail", "more supermarket",
                "ratnadeep", "star bazaar", "reliance fresh", "smart bazaar", "reliance smart", "licious", "freshtohome", "amazon fresh", "flipkart minutes",
                "flipkart supermart", "big bazaar", "easyday", "vishal mega mart", "lulu hypermarket", "supermarket", "super market", "big market", "hypermarket", "grocery", "groceries", "provision store", "superstore", "sabzi"),
            listOf("milk", "dairy", "vegetables", "fruits", "provisions", "mart", "paneer", "eggs")),
        Rule(Category.FOOD,
            listOf("zomatoonline", "swiggyfood", "bundl", "bundl technologies", "dineout", "eazydiner", "chai point", "chai sutta bar", "burger singh", "la pinoz", "lapinoz", "oven story", "ovenstory", "mojo pizza", "wendys", "popeyes", "krispy kreme", "sagar ratna", "a2b", "adyar ananda bhavan", "paradise biryani", "meghana foods", "smoke house deli", "irani cafe", "nandos", "california burrito", "pizza express", "kwality walls", "amul",
                "swiggy", "zomato", "eatsure", "eatclub", "restaurant", "restaurants", "cafe", "starbucks", "mcdonald", "mcdonalds", "burger king", "pizza hut",
                "kfc", "domino", "dominos", "taco bell", "faasos", "behrouz", "box8", "rebel foods", "subway", "haldiram", "haldirams", "chaayos", "third wave coffee",
                "blue tokai", "barbeque nation", "wow momo", "biryani", "dhaba", "bakery", "bakers", "pastry", "sweets", "mithai", "cafe coffee day", "ccd", "theobroma",
                "baskin robbins", "naturals ice cream", "dunkin", "costa coffee", "tim hortons", "magicpin", "food court", "canteen", "mess", "tiffin", "snacks", "juice"),
            listOf("food", "foods", "dining", "coffee", "tea", "chai", "kitchen", "eatery", "pizza", "burger", "sweet")),
        Rule(Category.FUEL,
            listOf("petrol", "diesel", "fuel", "hpcl", "bpcl", "iocl", "indian oil", "indianoil", "bharat petroleum", "hindustan petroleum", "shell", "nayara",
                "jio bp", "filling station", "fuel station", "petrol pump", "service station", "cng"), listOf("petroleum")),
        Rule(Category.TRAVEL,
            listOf("uberindia", "uber india", "rapidobike", "indianrailways", "irctc ecatering", "confirmtkt", "railyatri", "zingbus", "intrcity", "flixbus", "vogo", "quick ride", "bluesmart", "evera", "indrive", "mmt", "yatra online", "akasa air", "air india express", "goair", "go first", "emirates", "qatar airways", "etihad", "lufthansa", "singapore airlines", "hotelbooking", "treebo hotels", "fab hotels", "zostel", "goibibo", "railyatri",
                "uber", "ola", "olacabs", "rapido", "namma yatri", "blusmart", "metro", "dmrc", "bmrcl", "irctc", "fastag", "toll", "indigo", "interglobe", "air india",
                "vistara", "spicejet", "akasa", "makemytrip", "make my trip", "yatra", "goibibo", "cleartrip", "ixigo", "easemytrip", "redbus", "abhibus", "oyo",
                "airbnb", "booking com", "agoda", "treebo", "fabhotels", "hotel", "hotels", "resort", "airport", "airlines", "airline", "railway", "railways", "parking",
                "cab", "taxi", "zoomcar", "yulu", "bounce", "rail", "ksrtc", "msrtc", "tsrtc", "upsrtc"),
            listOf("travel", "travels", "trip", "bus", "train", "flight", "tour", "tours")),
        Rule(Category.SUBSCRIPTIONS,
            listOf("netflixupi", "spotifyindia", "googleplay", "google play", "playstore", "play store", "apple media", "itunes", "appstore", "app store", "jiosaavn", "hungama", "mxplayer", "alt balaji", "altbalaji", "voot", "eros now", "hoichoi", "curiositystream", "perplexity", "grammarly", "zoom us", "evernote", "1password", "nordvpn", "expressvpn", "surfshark", "lenskart gold", "flipkart plus", "headspace", "calm",
                "netflix", "spotify", "prime video", "amazon prime", "primevideo", "hotstar", "disney", "jiohotstar", "jiocinema", "sonyliv", "sony liv", "zee5",
                "youtube premium", "youtube music", "google one", "icloud", "apple com bill", "apple services", "audible", "gaana", "wynk", "chatgpt", "openai",
                "anthropic", "claude ai", "microsoft 365", "office 365", "adobe", "canva", "notion", "linkedin premium", "dropbox", "github", "kindle unlimited",
                "times prime", "swiggy one", "zomato gold", "subscription", "auto debit subscription"),
            listOf("membership", "renewal", "plan renewal")),
        Rule(Category.ENTERTAINMENT,
            listOf("paytminsider", "insider in", "ticketnew", "zomato district", "fun city", "smaaash", "playarena", "hamleys play", "big fm",
                "bookmyshow", "book my show", "pvr", "inox", "cinepolis", "cinema", "cinemas", "theatre", "multiplex", "paytm insider", "district", "steam",
                "playstation", "xbox", "nintendo", "epic games", "dream11", "mpl", "zupee", "concert", "smaaash", "timezone", "wonderla", "imagicaa", "bowling",
                "amusement", "club"),
            listOf("movie", "movies", "gaming", "games", "event", "events", "show")),
        Rule(Category.RENT,
            listOf("rent", "house rent", "room rent", "flat rent", "rent payment", "nobroker rent", "cred rent", "nestaway", "stanza living", "zolo", "colive",
                "landlord", "pg rent", "hostel", "paying guest"), listOf("lease")),
        Rule(Category.BILLS,
            listOf("airtelpayments", "airtel payments", "jio recharge", "jiorecharge", "vodafone idea", "vodafoneidea", "airtel prepaid", "airtel postpaid", "bsnl recharge", "act broadband", "tikona", "you broadband", "railwire", "den broadband", "gtpl", "asianet", "tata power ddl", "bses rajdhani", "bses yamuna", "adani gas", "mahanagar gas", "indraprastha gas", "gujarat gas", "torrent gas", "bbps", "bharat billpay", "electricity board",
                "electricity", "bescom", "tneb", "tangedco", "msedcl", "mseb", "cesc", "bses", "tata power", "adani electricity", "torrent power", "uppcl",
                "wbsedcl", "kseb", "apepdcl", "tsspdcl", "power bill", "water bill", "water board", "jal board", "indane", "hp gas", "bharat gas", "bharatgas",
                "piped gas", "igl", "mgl", "gail gas", "gas cylinder", "broadband", "act fibernet", "hathway", "excitel", "jio fiber", "jiofiber", "airtel xstream",
                "recharge", "prepaid", "postpaid", "mobile bill", "jio", "airtel", "vodafone", "vi", "bsnl", "mtnl", "tata play", "tata sky", "dish tv", "d2h",
                "sun direct", "dth", "society maintenance", "maintenance charges", "mygate", "nobrokerhood", "apartment", "utility", "utilities", "wifi"),
            listOf("bill", "bills", "bill payment", "billpay", "gas", "water", "maintenance")),
        Rule(Category.HEALTH,
            listOf("pharmeasy", "tata1mg", "onemg", "truemeds", "medkart", "frank ross", "wellness forever", "guardian pharmacy", "dava india", "davaindia", "tata health", "mfine", "cure fit", "curefit", "healthkart", "muscleblaze", "oziva", "redcliffe", "orange health", "neuberg", "sri diagnostics", "vijaya diagnostic", "cloudnine", "rainbow hospital", "motherhood hospital", "eye mantra", "dr agarwal", "vasan eye", "titan eye", "eyemyeye",
                "pharmacy", "pharma", "pharmeasy", "1mg", "tata 1mg", "netmeds", "medplus", "apollo", "apollo pharmacy", "practo", "hospital", "hospitals",
                "clinic", "diagnostics", "diagnostic", "thyrocare", "lal pathlabs", "dr lal", "metropolis", "healthians", "doctor", "dental", "dentist", "medical",
                "medicals", "chemist", "chemists", "medicine", "medicines", "opticals", "optical", "eye care", "cult fit", "cultfit", "cult", "gym", "fitness",
                "healthifyme", "physio", "ayurveda", "homeopathy", "nursing home", "max healthcare", "fortis", "manipal", "narayana", "aster", "medanta"),
            listOf("health", "healthcare", "care", "lab", "labs", "wellness")),
        Rule(Category.PERSONAL_CARE,
            listOf("nykaa e retail", "nykaafashion", "nykaa fashion", "purplle", "myglamm", "plum goodness", "wow skin", "bombay shaving", "beardo", "the man company", "minimalist", "dot key", "forest essentials", "kama ayurveda", "biotique", "lotus herbals", "yes madam", "bblunt", "geetanjali salon", "body craft", "vlcc", "kaya",
                "salon", "spa", "parlour", "parlor", "beauty parlour", "barber", "barbershop", "naturals salon", "lakme salon", "green trends", "jawed habib",
                "looks salon", "enrich", "nykaa", "purplle", "mamaearth", "sugar cosmetics", "the body shop", "bath body works", "grooming", "cosmetics", "unisex salon"),
            listOf("beauty", "makeover")),
        Rule(Category.EDUCATION,
            listOf("khan academy", "toppr", "embibe", "aakash", "fiitjee", "resonance", "testbook", "adda247", "gradeup", "leverage edu", "leap scholar", "idp", "british council", "ets toefl", "pearson", "cambridge", "amazon kindle", "notion press", "classplus",
                "school", "college", "university", "institute", "academy", "tuition", "tuitions", "coaching", "byju", "byjus", "unacademy", "vedantu",
                "physicswallah", "physics wallah", "udemy", "coursera", "upgrad", "simplilearn", "scaler", "great learning", "duolingo", "skillshare", "masterclass",
                "exam fee", "exam fees", "admission", "school fee", "school fees", "college fee", "college fees", "bookstore", "book store", "crossword", "sapna book"),
            listOf("education", "learning", "classes", "course", "books", "stationery")),
        Rule(Category.HOUSEHOLD,
            listOf("urbancompany", "livspace", "homelane", "pigeon", "borosil", "tupperware", "duroflex", "sleepwell", "kurlon", "nilkamal", "hometown", "home town", "fabindia home", "d decor", "bombay dyeing", "portico", "chumbak", "ugaoo", "nurserylive", "dyson", "eureka forbes", "aquaguard", "kent ro", "livpure", "pureit",
                "urban company", "urbanclap", "urban clap", "ikea", "pepperfry", "home centre", "homecentre", "wakefit", "sleepycat", "the sleep company",
                "durian", "godrej interio", "furniture", "furnishing", "hardware", "plumber", "electrician", "carpenter", "laundry", "dry clean", "dry cleaners",
                "uclean", "pest control", "housejoy", "maid", "housekeeping", "home appliances", "kitchenware"),
            listOf("repair", "repairs", "services", "home")),
        Rule(Category.SHOPPING,
            listOf("amazonpay", "amazon pay", "amazonin", "amazon in", "amazonseller", "flipkartinternet", "flipkart internet", "myntradesigns", "myntra designs", "meeshoonline", "ajioonline", "tatacliq", "tata neu", "tataneu", "nykaafashion", "shoppersstop", "croma retail", "vijaysales", "reliance retail", "relianceretail", "reliance jio mart", "jiomart digital", "decathlonsports", "decathlon sports", "lenskartsolutions", "lenskart solutions", "boat lifestyle", "imaginestore", "unicorn store", "aptronix", "poorvika", "sangeetha mobiles", "lot mobiles", "pai international", "girias", "croma", "bewakoof", "souled store", "the souled store", "snitch", "rare rabbit", "jack jones", "vero moda", "marks spencer", "marks and spencer", "superdry", "tommy hilfiger", "calvin klein", "us polo", "allen solly", "van heusen", "louis philippe", "peter england", "raymond", "manyavar", "fabindia", "biba", "w for woman", "aurelia", "global desi", "libas", "sabyasachi", "kalyan jewellers", "malabar gold", "joyalukkas", "pc jeweller", "bluestone", "giva", "mia by tanishq", "zivame", "clovia", "skechers", "crocs", "woodland", "red tape", "redtape", "metro shoes", "mochi", "campus shoes", "asics", "new balance", "reebok", "fila", "hrx", "wrogn", "roadster", "urbanic", "shein", "temu", "aliexpress", "ebay", "etsy", "ikea", "sharaf dg", "iplanet", "headphone zone", "fire boltt", "firebolt", "boult", "realme", "vivo", "oppo", "motorola", "hp store", "lenovo", "asus", "acer", "logitech", "sony center", "whirlpool", "haier", "voltas", "bosch", "philips", "havells", "usha", "bajaj electricals", "prestige xclusive", "miniso", "daiso", "mumuso", "hamleys", "toys r us", "funskool", "mothercare", "hopscotch", "babyhug", "the moms co", "pepe jeans", "spykar", "killer jeans", "flying machine", "being human", "v mart", "vmart", "style union", "zudio", "yousta", "reliance centro", "ajio luxe", "tata cliq luxury", "nykaa man", "dmart ready",
                "amazon", "amzn", "flipkart", "myntra", "meesho", "ajio", "tata cliq", "tatacliq", "snapdeal", "shopsy", "zara", "h m", "uniqlo", "croma",
                "reliance digital", "reliance trends", "trends", "vijay sales", "decathlon", "lenskart", "westside", "pantaloons", "max fashion", "shoppers stop",
                "lifestyle", "bata", "nike", "adidas", "puma", "levis", "apple store", "imagine", "samsung", "oneplus", "xiaomi", "mi store", "boat",
                "firstcry", "hamleys", "tanishq", "caratlane", "titan", "fastrack", "mall", "clothing", "fashion", "footwear", "electronics", "jewellers", "jewellery"),
            listOf("shopping", "store", "stores", "retail", "enterprises", "traders")),
        Rule(Category.INSURANCE,
            listOf("policybazaar", "digit insurance", "tata aig", "reliance general", "future generali", "royal sundaram", "sbi general", "iffco tokio", "manipalcigna", "bajaj allianz life", "pnb metlife", "canara hsbc", "aegon", "edelweiss tokio", "bharti axa", "ditto insurance", "insurancedekho", "turtlemint", "coverfox",
                "insurance", "lic", "lic of india", "life insurance", "policybazaar", "policy bazaar", "hdfc life", "hdfc ergo", "icici pru", "icici prudential",
                "icici lombard", "sbi life", "sbi general", "max life", "tata aia", "bajaj allianz", "star health", "niva bupa", "care health", "acko", "go digit",
                "new india assurance", "united india", "oriental insurance", "kotak life", "aditya birla health", "policy premium", "insurance premium"),
            listOf("premium", "policy")),
        Rule(Category.LOAN_EMI,
            listOf("bajajfinserv", "bajajfin", "homecredit", "hdbfs", "tvs credit", "hero fincorp", "mahindra finance", "shriram finance", "cholamandalam", "l t finance", "lnt finance", "poonawalla", "iifl", "piramal", "aditya birla finance", "fibe", "earlysalary", "truebalance", "stashfin", "money tap", "moneytap", "kissht", "paysense", "dmi finance", "axio", "capital float", "olamoney postpaid", "amazon pay later", "flipkart pay later", "paytm postpaid",
                "emi", "loan", "loan repayment", "loan emi", "bajaj finserv", "bajaj finance", "home credit", "tata capital", "hdb financial", "muthoot", "manappuram",
                "fullerton", "idfc first loan", "kreditbee", "moneyview", "navi", "lazypay", "simpl", "slice", "zestmoney", "cashe", "mpokket", "credit card bill",
                "cc payment", "bnpl"), listOf("repayment", "instalment", "installment")),
        Rule(Category.FEES,
            listOf("annual fee", "joining fee", "late fee", "late payment fee", "processing fee", "convenience fee", "service charge", "service charges", "sms charges",
                "sms alert charges", "debit card charges", "card charges", "atm charges", "min bal", "minimum balance", "non maintenance", "penalty", "penal charges",
                "bank charges", "chrgs", "chg", "amc charges"), listOf("charges", "fee", "fees")),
        Rule(Category.TAXES,
            listOf("income tax", "incometax", "tin nsdl", "tds", "advance tax", "self assessment tax", "gst payment", "gstin payment", "challan", "property tax",
                "municipal tax", "professional tax", "road tax", "e challan", "echallan", "traffic challan"), listOf("tax", "taxes")),
        Rule(Category.GIFTS,
            listOf("donation", "donations", "charity", "ngo", "temple", "mandir", "church", "masjid", "mosque", "gurudwara", "giveindia",
                "give india", "ketto", "milaap", "pm cares", "cry", "akshaya patra", "igp", "ferns n petals", "fnp", "archies", "gift", "gifts", "gift card", "giftcard"),
            listOf("offering", "foundation")),
        Rule(Category.INVESTMENT,
            listOf("zerodhabroking", "zerodha broking", "growwpay", "upstoxsecurities", "angelone", "angel one", "paytmmoney", "etmoney", "scripbox", "jar app", "gullak", "fi money", "jupiter money", "stable money", "stablemoney", "wint wealth", "grip invest", "goldenpi", "smallcase technologies", "mstock", "mirae asset", "kotak securities", "hdfc securities", "icici securities", "sbi securities", "geojit", "edelweiss", "nuvama", "vested", "indmoney us stocks", "kfintech", "camsonline", "cams",
                "zerodha", "groww", "upstox", "angel one", "angel broking", "indmoney", "kuvera", "paytm money", "et money", "smallcase", "coin by zerodha",
                "mutual fund", "mutual funds", "sip", "nps", "ppf", "amc", "securities", "coindcx", "wazirx", "coinswitch", "equity", "bse", "nse", "cdsl",
                "nsdl", "digital gold", "safegold", "augmont", "fixed deposit", "recurring deposit", "uti", "sbi mf", "hdfc mf", "icici pru mf", "nippon india",
                "axis mf", "mirae", "parag parikh", "ppfas", "dsp", "motilal oswal", "5paisa", "dhan", "fyers", "sharekhan", "icicidirect"),
            listOf("investment", "invest", "stocks", "gold", "deposit")),
        Rule(Category.CASH,
            listOf("atm", "cash withdrawal", "nfs", "cash wdl", "atm wdl", "atw", "cash withdrawn", "withdrawn at atm", "cardless cash"), listOf("cash")),
    )

    private val transferWords = listOf("upi", "transfer", "transferred", "sent to", "paid to", "vpa", "imps", "neft", "rtgs", "cred", "phonepe", "google pay",
        "gpay", "paytm", "bhim", "ybl", "okaxis", "oksbi", "okhdfcbank", "okicici", "ibl", "axl")

    private val incomeWords = listOf("salary", "sal", "payroll", "stipend", "dividend", "interest", "int pd", "wages", "bonus", "incentive", "commission", "pension", "rent received")
    private val refundWords = listOf("refund", "refunded", "cashback", "cash back", "reversal", "reversed", "returned", "credited back", "reimbursement", "chargeback")

    /** Payment gateways and POS prefixes that show up glued onto shop handles ("meesho.payu@", "VPS*SWIGGY"); they say nothing about the shop. */
    val gatewayWords = setOf("rzp", "razorpay", "payu", "pyu", "payumoney", "cashfree", "cf", "ccavenue", "billdesk", "juspay", "pinelabs", "phonepe", "paytm",
        "upi", "pg", "online", "pvt", "ltd", "limited", "pvtltd", "private", "pri", "india", "in", "inr", "payments", "payment", "pay", "merchant", "mer",
        "com", "co", "www", "vps", "vin", "pos", "ecom", "bil", "inb", "ind", "instamojo", "easebuzz", "airpay", "stripe", "bharatpe", "payglocal", "zaakpay", "mswipe")

    /**
     * Words that are ordinary vocabulary rather than one shop's name. They are matched as whole words only;
     * brand names are also found glued to other letters ("decathlonsports", "uberindia", "zeptomarketplace").
     */
    private val genericWords = setOf("restaurant", "restaurants", "cafe", "bakery", "bakers", "pastry", "sweets", "biryani", "dhaba", "canteen", "mess", "tiffin",
        "food court", "petrol", "diesel", "fuel", "shell", "metro", "toll", "hotel", "hotels", "resort", "airport", "airlines", "airline", "railway", "railways",
        "parking", "taxi", "rail", "bounce", "subscription", "cinema", "cinemas", "theatre", "multiplex", "district", "steam", "concert", "bowling", "amusement",
        "club", "rent", "house rent", "room rent", "landlord", "hostel", "electricity", "broadband", "recharge", "prepaid", "postpaid", "apartment", "utility",
        "utilities", "wifi", "pharmacy", "pharma", "hospital", "hospitals", "clinic", "diagnostics", "diagnostic", "doctor", "dental", "dentist", "medical",
        "medicals", "chemist", "chemists", "medicine", "medicines", "opticals", "optical", "cult", "fitness", "physio", "ayurveda", "homeopathy", "salon", "spa",
        "parlour", "parlor", "barber", "barbershop", "grooming", "cosmetics", "school", "college", "university", "institute", "academy", "tuition", "tuitions",
        "coaching", "admission", "bookstore", "furniture", "furnishing", "hardware", "plumber", "electrician", "carpenter", "laundry", "maid", "housekeeping",
        "trends", "imagine", "lifestyle", "mall", "clothing", "fashion", "footwear", "electronics", "jewellers", "jewellery", "insurance", "loan", "navi",
        "slice", "simpl", "penalty", "challan", "donation", "donations", "charity", "temple", "mandir", "church", "masjid", "mosque", "gurudwara", "gift",
        "gifts", "securities", "equity", "supermarket", "hypermarket", "grocery", "groceries", "kirana", "social", "looks", "only", "max", "mango", "noise",
        "nothing", "ring", "spaces", "jar", "grow", "allen", "apple", "arrow", "centro", "aha", "proton", "calm", "hinge", "slack", "figma", "kindle", "dell")

    private val gluable: List<Pair<String, Rule>> by lazy {
        rules.flatMap { r -> r.strong.map { it to r } }
            .filter { (kw, _) -> kw.length >= 4 && ' ' !in kw && kw !in genericWords && kw.all { it.isLetterOrDigit() } }
            .sortedByDescending { it.first.length }
    }
    private val multiWordBrands: List<String> by lazy { rules.flatMap { it.strong }.filter { ' ' in it && it !in genericWords }.sortedByDescending { it.length } }
    private val gluableSet: Set<String> by lazy { gluable.mapTo(HashSet()) { it.first } }

    private val channelPrefixes = listOf("", "pos", "vps", "vin", "ecom", "upi", "pay", "bbps", "rzp")

    /** Brand keywords that start a longer word ("decathlon" in "decathlonsports", or "poszomato" -> "zomato"). */
    private fun gluedKeywords(words: List<String>): Set<String> {
        val out = HashSet<String>()
        for (raw in words) {
            for (prefix in channelPrefixes) {
                val w = if (prefix.isEmpty()) raw else if (raw.startsWith(prefix) && raw.length >= prefix.length + 4) raw.removePrefix(prefix) else continue
                if (w in gluableSet) out.add(w)
                for (len in 4 until w.length) {
                    val p = w.substring(0, len)
                    if (p in gluableSet) out.add(p)
                }
            }
        }
        return out
    }

    /** Shop-side handle text from the message ("decathlonsports" from "to VPA decathlonsports@hdfcbank"). */
    private val handleRegex = Regex("([A-Za-z0-9._\\-]{3,})@[A-Za-z]{2,}")
    private fun handles(body: String) = handleRegex.findAll(body).map { it.groupValues[1].lowercase() }.toList()

    private fun tokens(s: String) = s.lowercase().split(splitter).filter { it.isNotEmpty() && it !in gatewayWords }

    /** A QR / soundbox payment to a small shop whose name the SMS doesn't carry. */
    private val qrCode = Regex("q\\d{6,}.*")
    fun isQrHandle(handle: String): Boolean {
        val h = handle.lowercase()
        return h.startsWith("paytmqr") || h.startsWith("bharatpe") || qrCode.matches(h) || h.startsWith("mab.") ||
            h.startsWith("getepay") || h.startsWith("yespay") || h.startsWith("pinelabs") || h.startsWith("mswipe") || h.startsWith("bhartipe") ||
            h.startsWith("ombk.") || h.startsWith("paytm-") || h.startsWith("gpay-") || h.startsWith("qr") || h.startsWith("stq") || h.startsWith("eazypay")
    }

    /**
     * The shop's brand when a name or handle starts with one ("Myntra Designs" → "Myntra",
     * "Decathlonsports" → "Decathlon", "Cashfree Purplle" → "Purplle"); null if none is known.
     */
    fun brandOf(merchant: String?): String? {
        val raw = merchant ?: return null
        val toks = tokens(raw)
        val first = toks.firstOrNull() ?: return null
        val joined = toks.joinToString(" ")
        // Multi-word brands first ("swiggy instamart", "tata cliq")
        multiWordBrands
            .firstOrNull { (" $joined ").contains(" $it ") && joined.startsWith(it.substringBefore(' ')) }?.let { return pretty(it) }
        if (first in gluableSet) return pretty(first)
        // Longest brand the word starts with
        for (len in first.length - 1 downTo 4) { val p = first.substring(0, len); if (p in gluableSet) return pretty(p) }
        // POS / bank gateway prefix with "*" (e.g. "PNB*IRCTC Ticketing", "PYU*MYNTRA")
        if ('*' in raw) {
            val afterStar = raw.substringAfter('*').trim()
            if (afterStar.isNotEmpty()) brandOf(afterStar)?.let { return it }
        }
        return null
    }

    private val prettyNames = mapOf(
        "amzn" to "Amazon", "amazonpay" to "Amazon", "amazonin" to "Amazon", "amazonseller" to "Amazon", "olacabs" to "Ola", "uberindia" to "Uber",
        "bookmyshow" to "BookMyShow", "makemytrip" to "MakeMyTrip", "bigbasket" to "BigBasket", "firstcry" to "FirstCry", "tatacliq" to "Tata CLiQ",
        "jiomart" to "JioMart", "pharmeasy" to "PharmEasy", "1mg" to "Tata 1mg", "tata1mg" to "Tata 1mg", "onemg" to "Tata 1mg", "irctc" to "IRCTC",
        "swiggystores" to "Swiggy Instamart", "swiggy stores" to "Swiggy Instamart", "swiggyinstamart" to "Swiggy Instamart", "zeptomarketplace" to "Zepto",
        "flipkartinternet" to "Flipkart", "myntradesigns" to "Myntra", "meeshoonline" to "Meesho", "ajioonline" to "Ajio", "decathlonsports" to "Decathlon",
        "lenskartsolutions" to "Lenskart", "netflixupi" to "Netflix", "zomatoonline" to "Zomato", "swiggyfood" to "Swiggy", "shoppersstop" to "Shoppers Stop",
        "vijaysales" to "Vijay Sales", "relianceretail" to "Reliance Retail", "urbancompany" to "Urban Company", "paytminsider" to "Paytm Insider",
        "googleplay" to "Google Play", "spotifyindia" to "Spotify", "bajajfinserv" to "Bajaj Finserv", "bajajfin" to "Bajaj Finserv", "homecredit" to "Home Credit",
        "zerodhabroking" to "Zerodha", "angelone" to "Angel One", "paytmmoney" to "Paytm Money", "etmoney" to "ET Money", "upstoxsecurities" to "Upstox",
        "airtelpayments" to "Airtel", "jiorecharge" to "Jio", "vodafoneidea" to "Vi", "nykaafashion" to "Nykaa Fashion", "kfc" to "KFC", "pvr" to "PVR",
        "hpcl" to "HPCL", "bpcl" to "BPCL", "iocl" to "IOCL", "lic" to "LIC", "dmart" to "DMart", "boat" to "boAt", "hrx" to "HRX", "mmt" to "MakeMyTrip",
        "youtube premium" to "YouTube Premium", "flipkart internet" to "Flipkart", "myntra designs" to "Myntra", "nykaa e retail" to "Nykaa",
        "decathlon sports" to "Decathlon", "lenskart solutions" to "Lenskart", "amazon pay" to "Amazon", "amazon in" to "Amazon", "zepto marketplace" to "Zepto",
        "uber india" to "Uber", "tata neu" to "Tata Neu", "tata cliq" to "Tata CLiQ", "nykaa fashion" to "Nykaa Fashion", "bundl technologies" to "Swiggy",
        "jiomart digital" to "JioMart", "croma retail" to "Croma", "boat lifestyle" to "boAt", "mcdonalds" to "McDonald's", "mcdonald" to "McDonald's", "dominos" to "Domino's", "domino" to "Domino's",
    )
    private fun pretty(kw: String) = prettyNames[kw] ?: kw.split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }

    private val splitter = Regex("[^\\p{L}\\p{N}]+")
    private fun norm(s: String) = " " + s.lowercase().replace(splitter, " ").trim() + " "
    /** Keywords already in " word " form, worked out once instead of on every message. */
    private val padded = java.util.concurrent.ConcurrentHashMap<String, String>()
    private fun pad(kw: String): String = padded.getOrPut(kw) { norm(kw) }
    private fun has(text: String, kw: String) = text.contains(pad(kw))

    private val cardSpendContextRegex = Regex(
        "\\b(?:credit\\s*card|debit\\s*card|cc\\s*(?:no|ending|xxxx|\\*)|avl\\.?\\s*(?:credit\\s*)?l(?:i)?m(?:i)?t|upi/p2m|pos\\b|ecom\\b)\\b",
        RegexOption.IGNORE_CASE
    )
    private val cardBillHintRegex = Regex(
        "\\b(?:credit\\s*card\\s+(?:bill\\s+)?payment|cc\\s+(?:bill\\s+)?payment|card\\s+bill\\s+payment)\\b|towards\\s+(?:the\\s+)?(?:payment\\s+of\\s+)?(?:your\\s+)?(?:\\w+\\s+){0,3}credit\\s*card",
        RegexOption.IGNORE_CASE
    )

    fun scoreCategories(merchant: String?, body: String, type: TransactionType): List<Pair<Category, Double>> {
        if (type == TransactionType.CREDIT) return emptyList()
        val m = norm(merchant.orEmpty())
        val b = norm(body)
        val glueTokens = (tokens(merchant.orEmpty()) + handles(body).flatMap { tokens(it) }).distinct()
        val glued = gluedKeywords(glueTokens)
        if (merchant?.equals(QR_MERCHANT, ignoreCase = true) == true && glued.isEmpty()) return emptyList()
        return rules.mapNotNull { rule ->
            var score = 0.0
            for (kw in rule.strong) {
                val spec = 1.0 + kw.length / 12.0
                if (has(m, kw)) score += 3 * spec
                else if (has(b, kw)) score += 1 * spec
                else if (kw in glued) score += 2.5 * spec
            }
            for (kw in rule.weak) {
                if (has(m, kw)) score += 0.6 else if (has(b, kw)) score += 0.2
            }
            if (score > 0.0) rule.category to score else null
        }.sortedByDescending { it.second }
    }

    fun classify(merchant: String?, body: String, type: TransactionType): Category {
        val m = norm(merchant.orEmpty())
        val b = norm(body)
        if (type == TransactionType.CREDIT) {
            val all = m + b
            return when {
                refundWords.any { has(all, it) } -> Category.REFUND
                incomeWords.any { has(all, it) } -> Category.INCOME
                else -> Category.INCOME
            }
        }
        val scored = scoreCategories(merchant, body, type)
        if (scored.isNotEmpty()) return scored.first().first
        if (!com.smartspend.ai.domain.ExpensePolicy.includeCreditCard &&
            (merchant?.trim()?.lowercase() in setOf("cred", "cred club") || body.contains("cred.club@", ignoreCase = true))
        ) {
            return Category.LOAN_EMI
        }
        if (merchant?.equals(QR_MERCHANT, ignoreCase = true) == true) return Category.OTHER
        val isCardPurchase = cardSpendContextRegex.containsMatchIn(body) && !cardBillHintRegex.containsMatchIn(body)
        if (!isCardPurchase && transferWords.any { has(m + b, it) }) return Category.TRANSFER
        return Category.OTHER
    }

    /**
     * Whether an automatic re-run may move a row from [old] to [new]: only out of the
     * catch-all buckets, or from a broad bucket into the finer one split out of it.
     */
    fun mayReplace(old: Category, new: Category): Boolean = when (old) {
        Category.OTHER, Category.TRANSFER -> new != Category.OTHER && new != Category.TRANSFER
        Category.TRAVEL -> new == Category.FUEL
        Category.BILLS -> new in setOf(Category.RENT, Category.SUBSCRIPTIONS, Category.FEES, Category.TAXES, Category.LOAN_EMI, Category.INSURANCE)
        Category.ENTERTAINMENT -> new == Category.SUBSCRIPTIONS
        Category.SHOPPING -> new in setOf(Category.PERSONAL_CARE, Category.HOUSEHOLD, Category.GIFTS)
        Category.HEALTH -> new == Category.PERSONAL_CARE
        Category.INVESTMENT -> new in setOf(Category.INSURANCE, Category.TAXES)
        else -> false
    }
}
