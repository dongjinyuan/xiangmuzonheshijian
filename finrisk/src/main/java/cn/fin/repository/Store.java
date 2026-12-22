package cn.fin.repository;

import cn.fin.model.*;

import java.util.List;

/** 最新记录优先。c 单据，e 日志，expected 为预期原状态，空值表示新增。 */
public interface Store {
    List<Claim> claims();

    List<Event> events();

    void save(Claim c, Event e, String expected);
}
