package com.idda.mvp.model

enum class ActionType(
    val label: String,
    val alarmTitle: String,
    val objects: List<String>,
) {
    Wash("씻기", "씻을 시간이야", listOf("칫솔", "양치컵", "수건")),
    Dishes("설거지", "설거지할 시간이야", listOf("수세미", "고무장갑", "주방세제")),
    Study("공부", "공부할 시간이야", listOf("책", "노트", "노트북")),
    GoOut("나가기", "나갈 시간이야", listOf("운동화", "현관문", "엘리베이터")),
}

data class DelayOption(
    val label: String,
    val minutes: Int,
)

val delayOptions = listOf(
    DelayOption("10분", 10),
    DelayOption("30분", 30),
    DelayOption("1시간", 60),
)
