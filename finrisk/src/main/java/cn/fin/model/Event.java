package cn.fin.model;

/** id 关联单号，actor 操作者，action 操作名称，opinion 事由或意见，time 操作时间。 */
public record Event(int id, String actor, String action, String opinion, String time) {}
