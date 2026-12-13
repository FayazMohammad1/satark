import {forward} from "../../proxy";
export const POST = (req: Request) => forward(req,"/webhooks/telegram");
