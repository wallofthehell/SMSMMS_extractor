fun cleanText(input: String): String {
    var bodyClean = input.replace("\r\n", " ").replace("\n", " ").replace("\r", " ").replace("\t", " ").replace("\u00A0", " ")
    bodyClean = bodyClean.replace(Regex(" +"), " ")
    return bodyClean
}

val test1 = "안녕하세요\n오늘 날씨가\n좋네요"
val test2 = "안녕하세요  오늘   날씨가 좋네요"
val test3 = "한글 문자열\u00A0테스트"

println("test1: '${cleanText(test1)}'")
println("test2: '${cleanText(test2)}'")
println("test3: '${cleanText(test3)}'")
