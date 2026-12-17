package org.satark.satark_mobile

/** Explicit preference, never inferred from location or SIM. */
internal data class Advice(val title: String, val risk: String, val payment: String,
    val secret: String, val access: String, val link: String, val respond: String,
    val choices: List<String>) {
    fun message(type: String) = when (type) {
        "secret" -> secret
        "access" -> access
        "link" -> link
        "payment" -> payment
        else -> risk
    }

    companion object {
        val languages = listOf("en","te","hi","ta","kn")
        val codes = listOf("scam","known","genuine","unsure","family")
        fun forCode(code: String?) = when(code) {
            "te" -> Advice("ఆగి తనిఖీ చేయండి","మోసం కావచ్చు. మీకు నమ్మకమైన వారితో మాట్లాడండి.",
                "ఇప్పుడు డబ్బు పంపకండి. ముందుగా నమ్మకమైన వ్యక్తికి ఫోన్ చేయండి.",
                "ఓటీపీ, పిన్ లేదా బ్యాంకు వివరాలను ఎవరికీ చెప్పకండి.",
                "స్క్రీన్ పంచుకోకండి. మీ ఫోన్‌ను ఇతరులు నియంత్రించడానికి అనుమతించకండి.",
                "ఈ లింక్‌ను తెరవకండి. అధికారిక యాప్‌లో తనిఖీ చేయండి.","స్పందించండి",
                listOf("ఇది మోసం","ఈ వ్యక్తి నాకు తెలుసు","లావాదేవీ నిజమైనది","నాకు స్పష్టత లేదు","కుటుంబాన్ని కాల్ చేయమని అడగండి"))
            "hi" -> Advice("रुकें और जाँचें","धोखा हो सकता है। किसी भरोसेमंद व्यक्ति से बात करें।",
                "अभी पैसे न भेजें। पहले किसी भरोसेमंद व्यक्ति को फ़ोन करें।",
                "ओटीपी, पिन या बैंक की जानकारी किसी को न दें।",
                "स्क्रीन साझा न करें और किसी को फ़ोन का नियंत्रण न दें।",
                "यह लिंक न खोलें। आधिकारिक ऐप में जाँचें।","जवाब दें",
                listOf("यह धोखा है","मैं इन्हें जानता हूँ","लेनदेन सही है","पक्का नहीं है","परिवार से कॉल करने को कहें"))
            "ta" -> Advice("நிறுத்தி சரிபாருங்கள்","மோசடியாக இருக்கலாம். நம்பகமானவரிடம் பேசுங்கள்.",
                "இப்போது பணம் அனுப்ப வேண்டாம். முதலில் நம்பகமானவரை அழையுங்கள்.",
                "ஓடிபி, பின் அல்லது வங்கி விவரங்களைப் பகிர வேண்டாம்.",
                "திரையைப் பகிரவோ பிறர் உங்கள் போனை இயக்க அனுமதிக்கவோ வேண்டாம்.",
                "இணைப்பைத் திறக்க வேண்டாம். அதிகாரப்பூர்வ செயலியில் சரிபாருங்கள்.","பதிலளி",
                listOf("இது மோசடி","இவரை எனக்குத் தெரியும்","பரிவர்த்தனை உண்மையானது","உறுதியாகத் தெரியவில்லை","குடும்பத்தினரை அழைக்கச் சொல்லுங்கள்"))
            "kn" -> Advice("ನಿಲ್ಲಿಸಿ ಪರಿಶೀಲಿಸಿ","ವಂಚನೆ ಆಗಿರಬಹುದು. ನಂಬಿಕೆಯ ವ್ಯಕ್ತಿಯೊಂದಿಗೆ ಮಾತನಾಡಿ.",
                "ಈಗ ಹಣ ಕಳುಹಿಸಬೇಡಿ. ಮೊದಲು ನಂಬಿಕೆಯ ವ್ಯಕ್ತಿಗೆ ಕರೆ ಮಾಡಿ.",
                "ಒಟಿಪಿ, ಪಿನ್ ಅಥವಾ ಬ್ಯಾಂಕ್ ವಿವರಗಳನ್ನು ಹಂಚಿಕೊಳ್ಳಬೇಡಿ.",
                "ಪರದೆಯನ್ನು ಹಂಚಿಕೊಳ್ಳಬೇಡಿ. ಫೋನ್ ನಿಯಂತ್ರಣವನ್ನು ಯಾರಿಗೂ ಕೊಡಬೇಡಿ.",
                "ಈ ಲಿಂಕ್ ತೆರೆಯಬೇಡಿ. ಅಧಿಕೃತ ಆ್ಯಪ್‌ನಲ್ಲಿ ಪರಿಶೀಲಿಸಿ.","ಪ್ರತಿಕ್ರಿಯಿಸಿ",
                listOf("ಇದು ವಂಚನೆ","ಇವರ ಪರಿಚಯ ನನಗಿದೆ","ವಹಿವಾಟು ನಿಜವಾಗಿದೆ","ಖಚಿತವಿಲ್ಲ","ಕರೆ ಮಾಡಲು ಕುಟುಂಬವನ್ನು ಕೇಳಿ"))
            else -> Advice("Pause and check","Possible scam. Check with someone you trust before sending money.",
                "Pause this payment. Call someone you trust to verify the request first.",
                "Keep verification codes, PINs and banking details private.",
                "Avoid sharing your screen or giving anyone control of your phone.",
                "Check this link before opening it. Use the official app instead.","Respond",
                listOf("This is a scam","I know this person","This transaction is genuine","I’m unsure","Ask family to call me"))
        }
    }
}
